package io.github.leejeongwoo1.badminton.checkin;

import io.github.leejeongwoo1.badminton.checkin.dto.CheckInRequest;
import io.github.leejeongwoo1.badminton.checkin.dto.CheckInResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CheckInService {

    /** 마지막 활동 후 이 시간이 지나면 자동 체크아웃 */
    static final Duration INACTIVE_LIMIT = Duration.ofMinutes(90);

    /**
     * 체크아웃 가능한 상태. PLAYING(게임 중)은 나갈 수 없다.
     * QUEUED는 대기열 취소, MATCHED는 게임 해체(나머지 3명은 다시 대기)가 함께 일어난다.
     */
    static final Set<CheckInStatus> CHECKOUT_ALLOWED = EnumSet.of(
            CheckInStatus.RESTING, CheckInStatus.QUEUED, CheckInStatus.MATCHED, CheckInStatus.AWAITING_RESULT);

    /** 따로 정리할 것 없이 상태만 바꾸면 되는 상태 → 자동 체크아웃을 UPDATE 한 번으로 처리 */
    static final Set<CheckInStatus> SIMPLE_CHECKOUT = EnumSet.of(
            CheckInStatus.RESTING, CheckInStatus.AWAITING_RESULT);

    /** 대기열 취소·게임 해체가 함께 필요한 상태 → 자동 체크아웃도 한 명씩 checkOut()으로 */
    static final Set<CheckInStatus> QUEUE_CHECKOUT = EnumSet.of(CheckInStatus.QUEUED, CheckInStatus.MATCHED);

    private final CheckInRepository checkInRepository;
    private final QueueService queueService;
    private final MatchingService matchingService;
    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    private static final String AUTO_CHECKOUT_MESSAGE = "90분 동안 활동이 없어 체크아웃됐어요";

    /** 체크인: 운영 시간 + 반경 안 + 진행 중인 체크인 없음 */
    @Transactional
    public CheckInResponse checkIn(Long userId, Long gymId, CheckInRequest request) {
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        // 승인 전·반려된 체육관에는 체크인할 수 없다 (없는 체육관처럼)
        Gym gym = gymRepository.findByIdAndStatus(gymId, GymApprovalStatus.APPROVED)
                .orElseThrow(() -> new BusinessException(ErrorCode.GYM_NOT_FOUND));

        if (!OperatingHours.isOpen(gym.getOpenTime(), gym.getCloseTime(), LocalTime.now(clock))) {
            throw new BusinessException(ErrorCode.OUTSIDE_OPERATING_HOURS);
        }

        double distance = GeoDistance.meters(
                request.latitude().doubleValue(), request.longitude().doubleValue(),
                gym.getLatitude().doubleValue(), gym.getLongitude().doubleValue());
        if (distance > gym.getAuthRadiusM()) {
            throw new BusinessException(ErrorCode.OUT_OF_RANGE);
        }

        if (checkInRepository.existsByUserIdAndCheckedOutAtIsNull(userId)) {
            throw new BusinessException(ErrorCode.ALREADY_CHECKED_IN);
        }

        CheckIn checkIn = CheckIn.create(userId, gymId, clock.instant());
        try {
            // 동시에 두 번 체크인하면 DB의 부분 유니크 인덱스(uq_check_ins_active_user)가 두 번째를 막는다
            checkInRepository.saveAndFlush(checkIn);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ALREADY_CHECKED_IN);
        }
        return CheckInResponse.of(checkIn, gym);
    }

    /** 내 현재 체크인 */
    @Transactional(readOnly = true)
    public CheckInResponse getCurrent(Long userId) {
        CheckIn checkIn = findActive(userId);
        Gym gym = gymRepository.findById(checkIn.getGymId())
                .orElseThrow(() -> new BusinessException(ErrorCode.GYM_NOT_FOUND));
        return CheckInResponse.of(checkIn, gym);
    }

    /** 나가기 */
    @Transactional
    public void checkOut(Long userId) {
        CheckIn checkIn = findActive(userId);
        CheckInStatus status = checkIn.getStatus();

        if (status == CheckInStatus.QUEUED && !queueService.leaveForCheckOut(checkIn.getId())) {
            // 대기열을 빼려는 순간 매칭됨 → 바뀐 상태(MATCHED 등)로 다시 판단
            status = checkInRepository.findById(checkIn.getId()).map(CheckIn::getStatus).orElse(status);
        }
        if (!CHECKOUT_ALLOWED.contains(status)) {
            throw new BusinessException(ErrorCode.CANNOT_CHECK_OUT);
        }
        if (status == CheckInStatus.MATCHED) {
            matchingService.dissolveForCheckOut(checkIn);   // 이미 게임이 시작됐으면 CANNOT_CHECK_OUT
        }

        // 위에서 판단한 상태 그대로일 때만 체크아웃 (그 사이 또 바뀌었으면 409)
        int updated = checkInRepository.checkOut(
                checkIn.getId(), EnumSet.of(status), CheckInStatus.CHECKED_OUT, clock.instant());
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CANNOT_CHECK_OUT);
        }
    }

    /**
     * 마지막 활동 후 90분이 지난 휴식·결과 입력 중 사용자를 한꺼번에 자동 체크아웃. 처리한 수를 돌려준다.
     * 대기 중·코트 대기 중인 사용자는 {@link #findInactiveQueuedUserIds}로 찾아 한 명씩 {@link #checkOut} 한다.
     */
    @Transactional
    public int checkOutInactive(Instant now) {
        List<CheckIn> inactive = checkInRepository.lockInactive(SIMPLE_CHECKOUT, now.minus(INACTIVE_LIMIT));
        if (inactive.isEmpty()) {
            return 0;
        }
        int count = checkInRepository.checkOutAll(inactive.stream().map(CheckIn::getId).toList(), now);
        events.publishEvent(PushEvent.of(inactive.stream().map(CheckIn::getUserId).toList(),
                PushType.AUTO_CHECKED_OUT, AUTO_CHECKOUT_MESSAGE, null));
        return count;
    }

    /** 대기 중·코트 대기 중 사용자의 자동 체크아웃 (대기열 취소·게임 해체 포함) + 알림 */
    @Transactional
    public void autoCheckOut(Long userId) {
        checkOut(userId);
        events.publishEvent(PushEvent.of(List.of(userId), PushType.AUTO_CHECKED_OUT, AUTO_CHECKOUT_MESSAGE, null));
    }

    /** 마지막 활동 후 90분이 지난 매칭 대기(QUEUED)·코트 대기(MATCHED) 사용자 */
    @Transactional(readOnly = true)
    public List<Long> findInactiveQueuedUserIds(Instant now) {
        return checkInRepository.findInactiveUserIds(QUEUE_CHECKOUT, now.minus(INACTIVE_LIMIT));
    }

    private CheckIn findActive(Long userId) {
        return checkInRepository.findByUserIdAndCheckedOutAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CHECKED_IN));
    }
}
