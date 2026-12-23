package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreResponse;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 게임 결과: 불참 신고, 점수 제출·수정, 결과 확정(MMR 반영), 무효 처리.
 *
 * 잠금 순서는 항상 "체육관 → 게임" (매칭과 같은 순서라 교착이 없다).
 * - 코트를 반납하는 작업(첫 점수 제출, 불참 신고, 40분 방치)은 체육관부터 잠근다 → 매칭·코트 배정과 겹치지 않음
 * - 점수 수정·확정은 게임만 잠근다 → 같은 게임의 점수 처리는 한 번에 하나씩
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GameResultService {

    static final Duration NO_SHOW_FROM = Duration.ofMinutes(3);
    static final Duration NO_SHOW_UNTIL = Duration.ofMinutes(10);
    /** 첫 제출 후 이 시간이 지나면 1차 판정 (확정 / 불일치 / 무효) */
    static final Duration COLLECT_WINDOW = Duration.ofMinutes(10);
    /** 첫 제출 후 이 시간이 지나면 불일치 마감 (확정 / 무효) */
    static final Duration DISPUTE_DEADLINE = Duration.ofMinutes(20);
    /** 점수 제출 없이 시작 후 이 시간이 지나면 방치된 게임으로 무효 */
    static final Duration ABANDON_AFTER = Duration.ofMinutes(40);

    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;
    private final ScoreSubmissionRepository scoreSubmissionRepository;
    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final CheckInRepository checkInRepository;
    private final QueueEntryRepository queueEntryRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    // ------------------------------------------------------------------
    // 점수 제출 / 수정
    // ------------------------------------------------------------------

    @Transactional
    public ScoreResponse submit(Long userId, Long gameId, ScoreRequest request) {
        return submit(userId, gameId, request, clock.instant());
    }

    /** 점수 제출. 게임의 첫 제출이면 게임 종료(코트 반납, 참가자 결과 입력 중) */
    @Transactional
    ScoreResponse submit(Long userId, Long gameId, ScoreRequest request, Instant now) {
        validateScore(request);
        Long gymId = gymIdOf(gameId);
        requireParticipant(gameId, userId);

        gymRepository.lockById(gymId);
        Game game = lockGame(gameId);
        GameStatus status = game.getStatus();
        if (status == GameStatus.WAITING_COURT) {
            throw new BusinessException(ErrorCode.INVALID_GAME_STATUS);
        }
        if (status != GameStatus.IN_PROGRESS && status != GameStatus.COLLECTING_SCORES) {
            throw new BusinessException(ErrorCode.RESULT_CLOSED);   // 불일치 수정 대기 중엔 이미 낸 사람의 수정(PUT)만
        }
        if (scoreSubmissionRepository.existsByGameIdAndUserId(gameId, userId)) {
            throw new BusinessException(ErrorCode.ALREADY_SUBMITTED);
        }

        Instant endedAt = game.getEndedAt();
        if (status == GameStatus.IN_PROGRESS) {
            endGame(game, userId, now);
            status = GameStatus.COLLECTING_SCORES;
            endedAt = now;
        }

        ScoreSubmission submission;
        try {
            submission = scoreSubmissionRepository.saveAndFlush(
                    ScoreSubmission.create(gameId, userId, request.teamAScore(), request.teamBScore(), now));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ALREADY_SUBMITTED);
        }
        // 점수를 낸 본인은 바로 휴식 → 다음 매칭 가능
        checkInRepository.changeStatusOfUsers(List.of(userId), CheckInStatus.AWAITING_RESULT, CheckInStatus.RESTING);

        status = judgeEarly(game, status, now);
        return new ScoreResponse(submission.getId(), status, deadline(status, endedAt));
    }

    @Transactional
    public ScoreResponse updateMine(Long userId, Long gameId, ScoreRequest request) {
        return updateMine(userId, gameId, request, clock.instant());
    }

    /** 내 점수 수정 (점수 입력 대기·불일치 수정 대기 중에만) */
    @Transactional
    ScoreResponse updateMine(Long userId, Long gameId, ScoreRequest request, Instant now) {
        validateScore(request);
        gymIdOf(gameId);
        requireParticipant(gameId, userId);

        Game game = lockGame(gameId);
        GameStatus status = game.getStatus();
        if (status != GameStatus.COLLECTING_SCORES && status != GameStatus.DISPUTED) {
            throw new BusinessException(ErrorCode.RESULT_CLOSED);
        }
        if (scoreSubmissionRepository.updateScore(gameId, userId, request.teamAScore(), request.teamBScore(), now) == 0) {
            throw new BusinessException(ErrorCode.SCORE_NOT_SUBMITTED);
        }
        Long submissionId = scoreSubmissionRepository.findByGameIdAndUserId(gameId, userId)
                .map(ScoreSubmission::getId).orElseThrow();

        status = judgeEarly(game, status, now);
        return new ScoreResponse(submissionId, status, deadline(status, game.getEndedAt()));
    }

    /**
     * 시간이 되기 전에 결과를 정할 수 있는 경우.
     * - 4명 모두 입력: 모두 같으면 확정, 다르면 불일치
     * - 불일치 수정 대기 중: 입력된 점수가 모두 같아지면 확정
     */
    private GameStatus judgeEarly(Game game, GameStatus status, Instant now) {
        List<ScoreSubmission> submissions = scoreSubmissionRepository.findByGameId(game.getId());
        boolean allSame = allSame(submissions);
        if (submissions.size() == 4 || status == GameStatus.DISPUTED) {
            if (allSame) {
                confirm(game, submissions.get(0), now);
                return GameStatus.CONFIRMED;
            }
            if (status == GameStatus.COLLECTING_SCORES) {
                gameRepository.transition(game.getId(), EnumSet.of(GameStatus.COLLECTING_SCORES), GameStatus.DISPUTED);
                notifyMismatch(game.getId(), submissions);
                return GameStatus.DISPUTED;
            }
        }
        return status;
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

    /** 첫 제출 후 10분: 모두 같으면 확정, 다르면 불일치, 0건이면 무효. 안 낸 사람은 휴식으로 풀어준다 */
    @Transactional
    public void closeCollecting(Long gameId, Instant now) {
        Game game = lockGame(gameId);
        if (game.getStatus() != GameStatus.COLLECTING_SCORES
                || game.getEndedAt().plus(COLLECT_WINDOW).isAfter(now)) {
            return;   // 그 사이 다른 요청이 처리했거나 아직 시간이 안 됨
        }
        List<ScoreSubmission> submissions = scoreSubmissionRepository.findByGameId(gameId);
        if (submissions.isEmpty()) {
            gameRepository.transition(gameId, EnumSet.of(GameStatus.COLLECTING_SCORES), GameStatus.VOIDED);
            log.info("점수 없음, 무효 gameId={}", gameId);
        } else if (allSame(submissions)) {
            confirm(game, submissions.get(0), now);
        } else {
            gameRepository.transition(gameId, EnumSet.of(GameStatus.COLLECTING_SCORES), GameStatus.DISPUTED);
            notifyMismatch(gameId, submissions);
        }
        releaseAwaitingPlayers(gameId);
    }

    /** 첫 제출 후 20분: 그 사이 모두 같아졌으면 확정, 아니면 무효 */
    @Transactional
    public void closeDisputed(Long gameId, Instant now) {
        Game game = lockGame(gameId);
        if (game.getStatus() != GameStatus.DISPUTED || game.getEndedAt().plus(DISPUTE_DEADLINE).isAfter(now)) {
            return;
        }
        List<ScoreSubmission> submissions = scoreSubmissionRepository.findByGameId(gameId);
        if (!submissions.isEmpty() && allSame(submissions)) {
            confirm(game, submissions.get(0), now);
        } else {
            gameRepository.transition(gameId, EnumSet.of(GameStatus.DISPUTED), GameStatus.VOIDED);
            log.info("불일치 마감, 무효 gameId={}", gameId);
        }
        releaseAwaitingPlayers(gameId);
    }

    /** 점수 제출 없이 시작 후 40분: 무효, 코트 반납, 참가자 휴식 */
    @Transactional
    public void voidAbandoned(Long gameId, Instant now) {
        gymRepository.lockById(gymIdOf(gameId));
        Game game = lockGame(gameId);
        if (game.getStatus() != GameStatus.IN_PROGRESS || game.getStartedAt().plus(ABANDON_AFTER).isAfter(now)) {
            return;
        }
        gameRepository.transition(gameId, EnumSet.of(GameStatus.IN_PROGRESS), GameStatus.VOIDED);
        courtRepository.release(game.getCourtId());
        checkInRepository.changeStatusOfUsers(playerIds(gameId), CheckInStatus.PLAYING, CheckInStatus.RESTING);
        log.info("방치된 게임 무효 gameId={}", gameId);
        events.publishEvent(new MatchingRequestedEvent(game.getGymId()));
    }

    // ------------------------------------------------------------------
    // 내부
    // ------------------------------------------------------------------

    /** 게임 종료: COLLECTING_SCORES, 코트 반납, 참가자 PLAYING → AWAITING_RESULT, 대기 게임에 코트 배정 요청 */
    private void endGame(Game game, Long submitterId, Instant now) {
        gameRepository.end(game.getId(), now);
        courtRepository.release(game.getCourtId());
        checkInRepository.changeStatusOfUsers(playerIds(game.getId()), CheckInStatus.PLAYING, CheckInStatus.AWAITING_RESULT);
        log.info("게임 종료(첫 점수 제출) gameId={} courtId={}", game.getId(), game.getCourtId());
        events.publishEvent(new MatchingRequestedEvent(game.getGymId()));
        List<Long> notYet = playerIds(game.getId()).stream().filter(u -> !u.equals(submitterId)).toList();
        events.publishEvent(PushEvent.of(notYet, PushType.SCORE_REQUEST, "점수를 확인해주세요 (10분)", game.getId()));
    }

    private void notifyMismatch(Long gameId, List<ScoreSubmission> submissions) {
        log.info("점수 불일치 gameId={}", gameId);
        events.publishEvent(PushEvent.of(submissions.stream().map(ScoreSubmission::getUserId).toList(),
                PushType.SCORE_MISMATCH, "입력한 점수가 서로 달라요 (10분 안에 수정)", gameId));
    }

    /** 결과 확정 + MMR 반영 (같은 팀은 같은 변화량, 두 팀 합은 0) */
    private void confirm(Game game, ScoreSubmission score, Instant now) {
        if (gameRepository.confirm(game.getId(), score.getTeamAScore(), score.getTeamBScore(), now) == 0) {
            return;   // 이미 확정·무효 처리됨
        }
        List<GamePlayer> players = gamePlayerRepository.findByGameId(game.getId());
        Map<Long, User> users = userRepository.lockAllById(players.stream().map(GamePlayer::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));

        double teamA = average(players, users, Team.A);
        double teamB = average(players, users, Team.B);
        int deltaA = MmrCalculator.teamADelta(teamA, teamB, score.getTeamAScore() > score.getTeamBScore());
        for (GamePlayer player : players) {
            int before = users.get(player.getUserId()).getMmr();
            int after = before + (player.getTeam() == Team.A ? deltaA : -deltaA);
            userRepository.updateMmr(player.getUserId(), after);
            gamePlayerRepository.recordMmr(game.getId(), player.getUserId(), before, after);
            events.publishEvent(PushEvent.of(List.of(player.getUserId()), PushType.RESULT_CONFIRMED,
                    resultMessage(player.getTeam(), score, after - before), game.getId()));
        }
        releaseAwaitingPlayers(game.getId());
        log.info("결과 확정 gameId={} {}:{} 팀A MMR {}{}", game.getId(), score.getTeamAScore(), score.getTeamBScore(),
                deltaA >= 0 ? "+" : "", deltaA);
    }

    /** 내 팀 기준 결과 문구: "21:18 승리! MMR +16" / "18:21 패배 MMR -16" */
    static String resultMessage(Team team, ScoreSubmission score, int delta) {
        int mine = team == Team.A ? score.getTeamAScore() : score.getTeamBScore();
        int theirs = team == Team.A ? score.getTeamBScore() : score.getTeamAScore();
        String mmr = "MMR " + (delta >= 0 ? "+" : "") + delta;
        return mine > theirs ? mine + ":" + theirs + " 승리! " + mmr : mine + ":" + theirs + " 패배 " + mmr;
    }

    private static double average(List<GamePlayer> players, Map<Long, User> users, Team team) {
        return players.stream().filter(p -> p.getTeam() == team)
                .mapToInt(p -> users.get(p.getUserId()).getMmr()).average().orElseThrow();
    }

    /** 점수를 안 낸 참가자(AWAITING_RESULT)를 휴식으로 */
    private void releaseAwaitingPlayers(Long gameId) {
        checkInRepository.changeStatusOfUsers(playerIds(gameId), CheckInStatus.AWAITING_RESULT, CheckInStatus.RESTING);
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

    private static void validateScore(ScoreRequest request) {
        if (!ScoreRule.isValid(request.teamAScore(), request.teamBScore())) {
            throw new BusinessException(ErrorCode.INVALID_SCORE);
        }
    }

    private static boolean allSame(List<ScoreSubmission> submissions) {
        return submissions.stream().allMatch(s -> s.sameScoreAs(submissions.get(0)));
    }

    /** 결과가 정해지는 시각 (점수 입력 대기 = 첫 제출 + 10분, 불일치 = + 20분, 그 밖 null) */
    static Instant deadline(GameStatus status, Instant endedAt) {
        return switch (status) {
            case COLLECTING_SCORES -> endedAt.plus(COLLECT_WINDOW);
            case DISPUTED -> endedAt.plus(DISPUTE_DEADLINE);
            default -> null;
        };
    }
}
