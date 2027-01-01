package io.github.leejeongwoo1.badminton.me;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.GameQueryService;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.me.dto.MeCurrentResponse;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeService {

    /** 이 상태일 때는 "내 게임"이 있다 (가장 최근에 매칭된 대기열 항목의 게임) */
    private static final Set<CheckInStatus> IN_GAME = EnumSet.of(CheckInStatus.MATCHED, CheckInStatus.PLAYING);

    /** 끝난 게임 (lastGame 후보). 해체·폐기(CANCELLED)는 기록이 없으므로 뺀다 */
    private static final Set<GameStatus> ENDED = EnumSet.of(GameStatus.ENDED, GameStatus.CONFIRMED, GameStatus.VOIDED);

    private final CheckInRepository checkInRepository;
    private final GymRepository gymRepository;
    private final QueueEntryRepository queueEntryRepository;
    private final GameQueryService gameQueryService;
    private final GameRepository gameRepository;

    public MeCurrentResponse getCurrent(Long userId) {
        CheckIn checkIn = checkInRepository.findByUserIdAndCheckedOutAtIsNull(userId).orElse(null);
        if (checkIn == null) {
            return MeCurrentResponse.NONE;
        }
        CheckInStatus status = checkIn.getStatus();
        String gymName = gymRepository.findById(checkIn.getGymId()).map(Gym::getName).orElse(null);
        MeCurrentResponse.CheckIn checkInView = new MeCurrentResponse.CheckIn(
                checkIn.getId(), checkIn.getGymId(), gymName, status, checkIn.getCheckedInAt());

        MeCurrentResponse.Queue queue = null;
        if (status == CheckInStatus.QUEUED) {
            queue = latestEntry(checkIn, QueueEntryStatus.WAITING)
                    .map(q -> new MeCurrentResponse.Queue(q.getId(), q.getModes().stream().sorted().toList(), q.getEnqueuedAt()))
                    .orElse(null);
        }

        GameSummary game = null;
        if (IN_GAME.contains(status)) {
            game = latestEntry(checkIn, QueueEntryStatus.MATCHED)
                    .map(q -> gameQueryService.getSummary(q.getGameId(), userId))
                    .orElse(null);
        }
        // 게임이 끝나면 바로 휴식이 되므로, 고를 승패가 남은 게임은 상태와 상관없이 따로 찾는다 (결과 팝업용)
        Long pendingResultGameId = gameRepository
                .findPendingResultGameIds(userId, checkIn.getCheckedInAt(), PageRequest.of(0, 1)).stream()
                .findFirst().orElse(null);

        MeCurrentResponse.LastGame lastGame = gameRepository
                .findRecentByPlayer(userId, checkIn.getCheckedInAt(), ENDED, PageRequest.of(0, 1)).stream()
                .findFirst()
                .map(g -> new MeCurrentResponse.LastGame(g.getId(), g.getStatus()))
                .orElse(null);

        return new MeCurrentResponse(checkInView, queue, game, pendingResultGameId, lastGame);
    }

    private Optional<QueueEntry> latestEntry(CheckIn checkIn, QueueEntryStatus status) {
        return queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkIn.getId(), status);
    }
}
