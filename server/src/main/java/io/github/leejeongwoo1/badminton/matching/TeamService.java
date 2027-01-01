package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.LeaveReason;
import io.github.leejeongwoo1.badminton.game.dto.TeamConfirmResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팀 확인 단계 (docs/매칭 시스템.md "팀 확인과 해산 규칙").
 * 매칭되면 게임은 CONFIRMING. 4명이 모두 {@code matching.confirm-timeout}(3분) 안에 확인하면 WAITING_COURT(코트 대기 줄),
 * 한 명이라도 빠지거나(빠지기·체크아웃) 시간이 지나면 팀 해산(CANCELLED):
 * 남은 사람은 원래 매칭 시작 시각 그대로 다시 대기, 빠진 사람은 대기에서 제외.
 * 모두 체육관 행을 잠그고 실행한다 (잠금 순서 체육관 → 게임, 매칭·코트 배정과 한 번에 하나씩).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TeamService {

    private final GymRepository gymRepository;
    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;
    private final QueueEntryRepository queueEntryRepository;
    private final CheckInRepository checkInRepository;
    private final MatchingService matchingService;
    private final MatchingProperties properties;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 이때까지 4명이 다 확인하지 않으면 해산 */
    public Instant confirmDeadline(Game game) {
        return game.getMatchedAt().plus(properties.confirmTimeout());
    }

    /**
     * "확인했어요". 여러 번 눌러도 한 번으로 친다.
     * 4번째 확인이면 코트 대기 줄에 서고(확인 끝난 순서), 빈 코트가 있으면 바로 게임 시작.
     */
    @Transactional
    public TeamConfirmResponse confirm(Long userId, Long gameId) {
        return confirm(userId, gameId, clock.instant());
    }

    @Transactional
    TeamConfirmResponse confirm(Long userId, Long gameId, Instant now) {
        Long gymId = gymIdOf(gameId);
        requireParticipant(gameId, userId);
        gymRepository.lockById(gymId);
        Game game = findGame(gameId);

        if (game.getStatus() != GameStatus.CONFIRMING) {
            if (game.getTeamConfirmedAt() != null && game.getStatus() != GameStatus.CANCELLED) {
                return new TeamConfirmResponse(gameId, game.getStatus(), 4);   // 이미 4명 확인 끝 (다시 누름)
            }
            throw new BusinessException(ErrorCode.INVALID_GAME_STATUS);       // 해산됨
        }
        if (now.isAfter(confirmDeadline(game))) {
            throw new BusinessException(ErrorCode.CONFIRM_TIME_OVER);         // 곧 스케줄러가 해산
        }
        gamePlayerRepository.confirmTeam(gameId, userId, now);
        List<GamePlayer> players = gamePlayerRepository.findByGameId(gameId);
        int confirmed = (int) players.stream().filter(p -> p.getTeamConfirmedAt() != null).count();
        if (confirmed < players.size()) {
            return new TeamConfirmResponse(gameId, GameStatus.CONFIRMING, confirmed);
        }

        if (gameRepository.joinCourtQueue(gameId, now) == 0) {
            throw new BusinessException(ErrorCode.INVALID_GAME_STATUS);
        }
        log.info("팀 확인 완료 gymId={} gameId={}", gymId, gameId);
        List<Long> userIds = players.stream().map(GamePlayer::getUserId).toList();
        if (matchingService.assignCourts(gymId, now).contains(gameId)) {
            return new TeamConfirmResponse(gameId, GameStatus.IN_PROGRESS, confirmed);   // 코트 배정 푸시는 거기서
        }
        events.publishEvent(PushEvent.of(userIds, PushType.MATCHED_WAITING_COURT,
                "4명 모두 확인했어요! 코트가 비면 바로 알려드릴게요", gameId));
        return new TeamConfirmResponse(gameId, GameStatus.WAITING_COURT, confirmed);
    }

    /**
     * 팀에서 빠지기: 확인 전("이번엔 빠질게요")이나 코트 대기 중("팀에서 빠지기").
     * 팀은 해산되고, 나는 휴식(대기에서 제외), 나머지 3명은 원래 순번으로 다시 대기. 게임이 시작됐으면 INVALID_GAME_STATUS.
     */
    @Transactional
    public void leave(Long userId, Long gameId) {
        Long gymId = gymIdOf(gameId);
        requireParticipant(gameId, userId);
        gymRepository.lockById(gymId);
        Game game = findGame(gameId);
        LeaveReason reason = switch (game.getStatus()) {
            case CONFIRMING -> LeaveReason.DECLINED;
            case WAITING_COURT -> LeaveReason.LEFT;
            default -> throw new BusinessException(ErrorCode.INVALID_GAME_STATUS);
        };
        List<Long> remaining = dissolve(game, Set.of(userId), reason, true, ErrorCode.INVALID_GAME_STATUS);
        events.publishEvent(PushEvent.of(remaining, PushType.GAME_CANCELLED,
                "참가자 한 명이 빠져서 다시 팀을 찾을게요", gameId));
    }

    /**
     * 확인 단계·코트 대기 중 체크아웃 → 팀 해산 (자동 체크아웃 포함).
     * 체크아웃 트랜잭션 안에서 호출된다 (나간 사람의 체크인 상태 변경은 호출한 쪽에서). 이미 게임이 시작됐으면 CANNOT_CHECK_OUT.
     */
    @Transactional
    public void dissolveForCheckOut(CheckIn checkIn) {
        gymRepository.lockById(checkIn.getGymId());
        Long gameId = queueEntryRepository
                .findFirstByCheckInIdAndStatusOrderByIdDesc(checkIn.getId(), QueueEntryStatus.MATCHED)
                .map(QueueEntry::getGameId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CANNOT_CHECK_OUT));
        List<Long> remaining = dissolve(findGame(gameId), Set.of(checkIn.getUserId()), LeaveReason.CHECKED_OUT,
                false, ErrorCode.CANNOT_CHECK_OUT);
        events.publishEvent(PushEvent.of(remaining, PushType.GAME_CANCELLED,
                "참가자가 나가서 다시 팀을 찾을게요", gameId));
    }

    /** 스케줄러용: 확인 시간이 지난 게임 */
    @Transactional(readOnly = true)
    public List<Long> findExpired(Instant now) {
        return gameRepository.findIdsConfirmingMatchedBefore(now.minus(properties.confirmTimeout()));
    }

    /** 확인 시간 초과: 확인 안 한 사람은 대기에서 제외(휴식 + "매칭이 취소됐어요"), 확인한 사람은 원래 순번으로 다시 대기 */
    @Transactional
    public void expire(Long gameId, Instant now) {
        gymRepository.lockById(gymIdOf(gameId));
        Game game = findGame(gameId);
        if (game.getStatus() != GameStatus.CONFIRMING || !now.isAfter(confirmDeadline(game))) {
            return;   // 그 사이 4명이 확인했거나 해산됨
        }
        Set<Long> late = gamePlayerRepository.findByGameId(gameId).stream()
                .filter(p -> p.getTeamConfirmedAt() == null)
                .map(GamePlayer::getUserId)
                .collect(Collectors.toSet());
        List<Long> remaining = dissolve(game, late, LeaveReason.TIMEOUT, true, ErrorCode.INVALID_GAME_STATUS);
        events.publishEvent(PushEvent.of(List.copyOf(late), PushType.MATCH_CANCELLED,
                "3분 안에 확인하지 않아 매칭이 취소됐어요", gameId));
        events.publishEvent(PushEvent.of(remaining, PushType.GAME_CANCELLED,
                "확인하지 않은 사람이 있어 다시 팀을 찾을게요", gameId));
    }

    /**
     * 팀 해산: 게임 CANCELLED, 빠진 사람(dropped) 기록·대기열 항목 취소(restDropped면 휴식으로),
     * 나머지는 원래 매칭 시작 시각 그대로 다시 대기(QUEUED). 커밋 후 그 체육관 매칭을 다시 돌린다.
     * 남은 사람의 사용자 번호를 돌려준다.
     */
    private List<Long> dissolve(Game game, Set<Long> dropped, LeaveReason reason, boolean restDropped,
                                ErrorCode whenNotDissolvable) {
        Long gameId = game.getId();
        if (gameRepository.dissolve(gameId) == 0) {
            throw new BusinessException(whenNotDissolvable);   // 그 사이 게임이 시작됨
        }
        Instant now = clock.instant();
        if (!dropped.isEmpty()) {
            gamePlayerRepository.markLeft(gameId, dropped, reason);
        }
        List<Long> checkInIds = queueEntryRepository.findByGameId(gameId).stream()
                .filter(q -> q.getStatus() == QueueEntryStatus.MATCHED)
                .map(QueueEntry::getCheckInId)
                .toList();
        Map<Long, Long> userOf = checkInRepository.findAllById(checkInIds).stream()
                .collect(Collectors.toMap(CheckIn::getId, CheckIn::getUserId));
        List<Long> droppedCheckIns = checkInIds.stream().filter(id -> dropped.contains(userOf.get(id))).toList();
        List<Long> others = checkInIds.stream().filter(id -> !dropped.contains(userOf.get(id))).toList();

        droppedCheckIns.forEach(id -> queueEntryRepository.cancelMatched(gameId, id, now));
        queueEntryRepository.returnToWaiting(gameId);
        checkInRepository.changeStatus(others, CheckInStatus.MATCHED, CheckInStatus.QUEUED);
        if (restDropped && !droppedCheckIns.isEmpty()) {
            checkInRepository.changeStatus(droppedCheckIns, CheckInStatus.MATCHED, CheckInStatus.RESTING);
        }
        log.info("팀 해산 gymId={} gameId={} 이유={} 빠진 사람={}", game.getGymId(), gameId, reason, dropped);
        events.publishEvent(new MatchingRequestedEvent(game.getGymId()));
        return others.stream().map(userOf::get).toList();
    }

    private Game findGame(Long gameId) {
        return gameRepository.findById(gameId).orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    private Long gymIdOf(Long gameId) {
        return gameRepository.findGymIdById(gameId).orElseThrow(() -> new BusinessException(ErrorCode.GAME_NOT_FOUND));
    }

    private void requireParticipant(Long gameId, Long userId) {
        if (!gamePlayerRepository.existsByGameIdAndUserId(gameId, userId)) {
            throw new BusinessException(ErrorCode.NOT_PARTICIPANT);
        }
    }
}
