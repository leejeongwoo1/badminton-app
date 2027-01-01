package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.game.dto.ResultResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingRequestedEvent;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 게임 결과: 승패 제출(처음 고른 것 = 게임 종료), 결과 집계(MMR 반영), 불참 신고, 방치된 게임 무효.
 *
 * 잠금 순서는 항상 "체육관 → 게임" (매칭과 같은 순서라 교착이 없다).
 * - 코트를 반납할 수 있는 작업(승패 제출, 불참 신고, 40분 방치)은 체육관부터 잠근다 → 매칭·코트 배정과 겹치지 않음
 * - 집계 마감(스케줄러)은 게임만 잠근다 → 같은 게임의 결과 처리는 한 번에 하나씩
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GameResultService {

    static final Duration NO_SHOW_FROM = Duration.ofMinutes(3);
    static final Duration NO_SHOW_UNTIL = Duration.ofMinutes(10);

    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;
    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final CheckInRepository checkInRepository;
    private final QueueEntryRepository queueEntryRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final GameResultProperties properties;
    private final Clock clock;

    // ------------------------------------------------------------------
    // 승패 제출
    // ------------------------------------------------------------------

    @Transactional
    public ResultResponse report(Long userId, Long gameId, ResultRequest request) {
        return report(userId, gameId, request.result(), clock.instant());
    }

    /**
     * 우리 팀 결과(이겼어요/졌어요)를 1번 고른다.
     * 게임의 첫 제출이면 게임 종료(코트 반납, 4명 모두 휴식, 나머지 3명에게 결과 고르기 알림).
     * 4명이 다 고르면 바로 판정한다.
     */
    @Transactional
    ResultResponse report(Long userId, Long gameId, GameResult result, Instant now) {
        Long gymId = gymIdOf(gameId);
        requireParticipant(gameId, userId);

        gymRepository.lockById(gymId);
        Game game = lockGame(gameId);
        GameStatus status = game.getStatus();
        if (status != GameStatus.IN_PROGRESS && status != GameStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_GAME_STATUS);   // 코트 대기 중, 또는 이미 집계가 끝남
        }
        if (gamePlayerRepository.report(gameId, userId, result, now) == 0) {
            throw new BusinessException(ErrorCode.ALREADY_SUBMITTED);
        }
        if (status == GameStatus.IN_PROGRESS) {
            endGame(game, userId, now);
            status = GameStatus.ENDED;
        }

        List<GamePlayer> players = gamePlayerRepository.findByGameId(gameId);
        if (players.stream().allMatch(p -> p.getReportedResult() != null)) {
            status = judge(game, players, now);
        }
        return new ResultResponse(gameId, status);
    }

    // ------------------------------------------------------------------
    // 불참 신고
    // ------------------------------------------------------------------

    @Transactional
    public void reportNoShow(Long userId, Long gameId, NoShowRequest request) {
        reportNoShow(userId, gameId, request, clock.instant());
    }

    /**
     * 게임 시작 후 3~10분 사이에만. 게임 폐기(CANCELLED), 코트 반납,
     * 불참자는 휴식, 나머지는 원래 대기 순번 그대로 다시 매칭 대기.
     */
    @Transactional
    void reportNoShow(Long userId, Long gameId, NoShowRequest request, Instant now) {
        Long gymId = gymIdOf(gameId);
        requireParticipant(gameId, userId);
        Set<Long> players = gamePlayerRepository.findByGameId(gameId).stream()
                .map(GamePlayer::getUserId).collect(Collectors.toSet());
        Set<Long> noShows = request.userIds() == null ? Set.of() : new HashSet<>(request.userIds());
        if (noShows.isEmpty() || noShows.contains(userId) || !players.containsAll(noShows)) {
            throw new BusinessException(ErrorCode.INVALID_NO_SHOW);
        }

        gymRepository.lockById(gymId);
        Game game = lockGame(gameId);
        if (game.getStatus() != GameStatus.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.INVALID_GAME_STATUS);
        }
        Duration elapsed = Duration.between(game.getStartedAt(), now);
        if (elapsed.compareTo(NO_SHOW_FROM) < 0) {
            throw new BusinessException(ErrorCode.TOO_EARLY);
        }
        if (elapsed.compareTo(NO_SHOW_UNTIL) > 0) {
            throw new BusinessException(ErrorCode.TOO_LATE);
        }

        gameRepository.transition(gameId, EnumSet.of(GameStatus.IN_PROGRESS), GameStatus.CANCELLED);
        courtRepository.release(game.getCourtId());
        gamePlayerRepository.markNoShow(gameId, noShows);

        // 불참자: 대기열 항목 취소 + 휴식
        for (CheckIn checkIn : checkInRepository.findByUserIdInAndCheckedOutAtIsNull(noShows)) {
            queueEntryRepository.cancelMatched(gameId, checkIn.getId(), now);
        }
        checkInRepository.changeStatusOfUsers(noShows, CheckInStatus.PLAYING, CheckInStatus.RESTING);

        // 나머지: 대기열 항목을 원래 enqueued_at 그대로 WAITING으로 되돌림 + 매칭 대기
        Set<Long> others = new HashSet<>(players);
        others.removeAll(noShows);
        queueEntryRepository.returnToWaiting(gameId);
        checkInRepository.changeStatusOfUsers(others, CheckInStatus.PLAYING, CheckInStatus.QUEUED);

        log.info("불참 신고로 게임 폐기 gameId={} noShows={}", gameId, noShows);
        events.publishEvent(PushEvent.of(others, PushType.GAME_CANCELLED, "참가자 불참으로 다시 매칭할게요", gameId));
        events.publishEvent(new MatchingRequestedEvent(gymId));   // 코트 반납 + 대기자 복귀 → 다시 매칭
    }

    // ------------------------------------------------------------------
    // 스케줄러가 게임마다 부르는 작업 (각각 별도 트랜잭션)
    // ------------------------------------------------------------------

    /** 게임 끝 후 collect-window가 지나면 지금까지 고른 승패로 판정 */
    @Transactional
    public void closeCollecting(Long gameId, Instant now) {
        Game game = lockGame(gameId);
        if (game.getStatus() != GameStatus.ENDED || resultDeadline(game).isAfter(now)) {
            return;   // 그 사이 4명이 다 골라 판정됐거나 아직 시간이 안 됨
        }
        judge(game, gamePlayerRepository.findByGameId(gameId), now);
    }

    /** 승패 없이 시작 후 abandon-after: 무효, 코트 반납, 참가자 휴식 */
    @Transactional
    public void voidAbandoned(Long gameId, Instant now) {
        gymRepository.lockById(gymIdOf(gameId));
        Game game = lockGame(gameId);
        if (game.getStatus() != GameStatus.IN_PROGRESS
                || game.getStartedAt().plus(properties.abandonAfter()).isAfter(now)) {
            return;
        }
        gameRepository.transition(gameId, EnumSet.of(GameStatus.IN_PROGRESS), GameStatus.VOIDED);
        courtRepository.release(game.getCourtId());
        checkInRepository.changeStatusOfUsers(playerIds(gameId), CheckInStatus.PLAYING, CheckInStatus.RESTING);
        log.info("방치된 게임 무효 gameId={}", gameId);
        events.publishEvent(new MatchingRequestedEvent(game.getGymId()));
    }

    /** 집계 마감 시각 (게임 끝 + collect-window). 승패를 모으는 중(ENDED)일 때만 의미가 있다 */
    public Instant resultDeadline(Game game) {
        return game.getEndedAt() == null ? null : game.getEndedAt().plus(properties.collectWindow());
    }

    public Duration collectWindow() {
        return properties.collectWindow();
    }

    public Duration abandonAfter() {
        return properties.abandonAfter();
    }

    // ------------------------------------------------------------------
    // 내부
    // ------------------------------------------------------------------

    /** 게임 종료: ENDED, 코트 반납, 참가자 PLAYING → RESTING(바로 다음 매칭 가능), 대기 게임에 코트 배정 요청 */
    private void endGame(Game game, Long reporterId, Instant now) {
        gameRepository.end(game.getId(), now);
        courtRepository.release(game.getCourtId());
        List<Long> players = playerIds(game.getId());
        checkInRepository.changeStatusOfUsers(players, CheckInStatus.PLAYING, CheckInStatus.RESTING);
        log.info("게임 종료(처음 고른 승패) gameId={} courtId={}", game.getId(), game.getCourtId());
        events.publishEvent(new MatchingRequestedEvent(game.getGymId()));
        List<Long> others = players.stream().filter(u -> !u.equals(reporterId)).toList();
        events.publishEvent(PushEvent.of(others, PushType.GAME_ENDED, "누가 이겼나요? 결과를 골라 주세요", game.getId()));
    }

    /**
     * 고른 승패를 "이긴 팀"으로 바꿔 비교한다.
     * 제출한 사람이 모두 같은 팀을 이겼다고 하면 확정(1명만 내도 확정) + MMR, 다르거나 0건이면 무효.
     */
    private GameStatus judge(Game game, List<GamePlayer> players, Instant now) {
        Set<Team> winners = players.stream()
                .filter(p -> p.getReportedResult() != null)
                .map(p -> p.getReportedResult().winnerFor(p.getTeam()))
                .collect(Collectors.toSet());
        if (winners.size() != 1) {
            gameRepository.transition(game.getId(), EnumSet.of(GameStatus.ENDED), GameStatus.VOIDED);
            log.info("승패 {} → 무효 gameId={}", winners.isEmpty() ? "없음" : "불일치", game.getId());
            return GameStatus.VOIDED;
        }
        confirm(game, winners.iterator().next(), now);
        return GameStatus.CONFIRMED;
    }

    /** 결과 확정 + MMR 반영 (같은 팀은 같은 변화량, 두 팀 합은 0) */
    private void confirm(Game game, Team winner, Instant now) {
        if (gameRepository.confirm(game.getId(), winner, now) == 0) {
            return;   // 이미 확정·무효 처리됨
        }
        List<GamePlayer> players = gamePlayerRepository.findByGameId(game.getId());
        Map<Long, User> users = userRepository.lockAllById(players.stream().map(GamePlayer::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));

        double teamA = average(players, users, Team.A);
        double teamB = average(players, users, Team.B);
        int deltaA = MmrCalculator.teamADelta(teamA, teamB, winner == Team.A);
        for (GamePlayer player : players) {
            int before = users.get(player.getUserId()).getMmr();
            int after = before + (player.getTeam() == Team.A ? deltaA : -deltaA);
            userRepository.updateMmr(player.getUserId(), after);
            gamePlayerRepository.recordMmr(game.getId(), player.getUserId(), before, after);
            events.publishEvent(PushEvent.of(List.of(player.getUserId()), PushType.RESULT_CONFIRMED,
                    resultMessage(player.getTeam() == winner, after - before), game.getId()));
        }
        log.info("결과 확정 gameId={} 이긴 팀 {} 팀A MMR {}{}", game.getId(), winner, deltaA >= 0 ? "+" : "", deltaA);
    }

    /** 내 팀 기준 결과 문구: "승리! MMR +16" / "패배 MMR -16" */
    static String resultMessage(boolean won, int delta) {
        String mmr = "MMR " + (delta >= 0 ? "+" : "") + delta;
        return won ? "승리! " + mmr : "패배 " + mmr;
    }

    private static double average(List<GamePlayer> players, Map<Long, User> users, Team team) {
        return players.stream().filter(p -> p.getTeam() == team)
                .mapToInt(p -> users.get(p.getUserId()).getMmr()).average().orElseThrow();
    }

    private List<Long> playerIds(Long gameId) {
        return gamePlayerRepository.findByGameId(gameId).stream().map(GamePlayer::getUserId).toList();
    }

    private Long gymIdOf(Long gameId) {
        return gameRepository.findGymIdById(gameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    /** 잠그면서 읽는다 (이 트랜잭션에서 처음 읽어야 최신 값: 그래서 앞에서 findById를 쓰지 않는다) */
    private Game lockGame(Long gameId) {
        return gameRepository.lockById(gameId).orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    private void requireParticipant(Long gameId, Long userId) {
        if (!gamePlayerRepository.existsByGameIdAndUserId(gameId, userId)) {
            throw new BusinessException(ErrorCode.NOT_PARTICIPANT);
        }
    }
}
