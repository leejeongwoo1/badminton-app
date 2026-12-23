package io.github.leejeongwoo1.badminton.queue;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.matching.MatchingRequestedEvent;
import io.github.leejeongwoo1.badminton.queue.dto.QueueEntryResponse;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QueueService {

    private final QueueEntryRepository queueEntryRepository;
    private final CheckInRepository checkInRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 매칭 시작: RESTING → QUEUED. 커밋 후 그 체육관 매칭을 비동기로 시도 */
    @Transactional
    public QueueEntryResponse enqueue(Long userId, QueueRequest request) {
        Set<GameMode> modes = toModes(request.modes());
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (modes.stream().anyMatch(mode -> !mode.allows(user.getGender()))) {
            throw new BusinessException(ErrorCode.INVALID_MODE_FOR_GENDER);
        }
        CheckIn checkIn = findActiveCheckIn(userId);

        Instant now = clock.instant();
        if (checkInRepository.startQueue(checkIn.getId(), now) == 0) {
            throw new BusinessException(notRestingError(checkIn.getId()));
        }
        QueueEntry entry = QueueEntry.create(checkIn.getId(), modes, now);
        try {
            queueEntryRepository.saveAndFlush(entry);
        } catch (DataIntegrityViolationException e) {
            // uq_queue_entries_waiting_check_in: 이미 대기 중인 항목이 있음 (조건부 UPDATE가 있어 보통은 일어나지 않음)
            throw new BusinessException(ErrorCode.NOT_RESTING);
        }
        events.publishEvent(new MatchingRequestedEvent(checkIn.getGymId()));
        return QueueEntryResponse.from(entry);
    }

    /** 매칭 취소: QUEUED → RESTING. 취소하는 순간 매칭됐으면 ALREADY_MATCHED */
    @Transactional
    public void cancel(Long userId) {
        CheckIn checkIn = findActiveCheckIn(userId);
        if (queueEntryRepository.cancelWaiting(checkIn.getId(), clock.instant()) == 0) {
            throw new BusinessException(notQueuedError(checkIn.getId()));
        }
        if (checkInRepository.changeStatus(List.of(checkIn.getId()), CheckInStatus.QUEUED, CheckInStatus.RESTING) == 0) {
            throw new BusinessException(ErrorCode.ALREADY_MATCHED);
        }
    }

    /**
     * 대기 중(QUEUED) 체크아웃: 대기열 항목만 취소 (체크인 상태는 호출한 쪽에서 CHECKED_OUT으로).
     * 그 사이 매칭됐으면 false.
     */
    @Transactional
    public boolean leaveForCheckOut(Long checkInId) {
        return queueEntryRepository.cancelWaiting(checkInId, clock.instant()) > 0;
    }

    private static Set<GameMode> toModes(List<GameMode> modes) {
        if (modes == null || modes.stream().noneMatch(Objects::nonNull)) {
            throw new BusinessException(ErrorCode.EMPTY_MODES);
        }
        Set<GameMode> set = EnumSet.noneOf(GameMode.class);
        modes.stream().filter(Objects::nonNull).forEach(set::add);
        return set;
    }

    private CheckIn findActiveCheckIn(Long userId) {
        return checkInRepository.findByUserIdAndCheckedOutAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CHECKED_IN));
    }

    /** 조건부 UPDATE가 실패한 뒤, 지금 상태를 다시 읽어 알맞은 에러를 고른다 */
    private ErrorCode notRestingError(Long checkInId) {
        CheckInStatus status = currentStatus(checkInId);
        return status == CheckInStatus.AWAITING_RESULT ? ErrorCode.RESULT_PENDING : ErrorCode.NOT_RESTING;
    }

    private ErrorCode notQueuedError(Long checkInId) {
        CheckInStatus status = currentStatus(checkInId);
        return status == CheckInStatus.MATCHED || status == CheckInStatus.PLAYING
                ? ErrorCode.ALREADY_MATCHED : ErrorCode.NOT_QUEUED;
    }

    private CheckInStatus currentStatus(Long checkInId) {
        return checkInRepository.findById(checkInId).map(CheckIn::getStatus).orElse(CheckInStatus.CHECKED_OUT);
    }
}
