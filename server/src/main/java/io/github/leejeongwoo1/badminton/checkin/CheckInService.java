package io.github.leejeongwoo1.badminton.checkin;

import io.github.leejeongwoo1.badminton.checkin.dto.CheckInRequest;
import io.github.leejeongwoo1.badminton.checkin.dto.CheckInResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CheckInService {

    /** 마지막 활동 후 이 시간이 지나면 자동 체크아웃 */
    static final Duration INACTIVE_LIMIT = Duration.ofMinutes(90);

    /**
     * 체크아웃 가능한 상태.
     * QUEUED(대기열 취소), MATCHED(게임 해체)는 매칭 기능을 만들 때 처리와 함께 추가한다.
     * PLAYING(게임 중)은 나갈 수 없다.
     */
    static final Set<CheckInStatus> CHECKOUT_ALLOWED = EnumSet.of(
            CheckInStatus.RESTING, CheckInStatus.AWAITING_RESULT);

    private final CheckInRepository checkInRepository;
    private final GymRepository gymRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /** 체크인: 운영 시간 + 반경 안 + 진행 중인 체크인 없음 */
    @Transactional
    public CheckInResponse checkIn(Long userId, Long gymId, CheckInRequest request) {
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        Gym gym = gymRepository.findById(gymId)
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
        int updated = checkInRepository.checkOut(
                checkIn.getId(), CHECKOUT_ALLOWED, CheckInStatus.CHECKED_OUT, clock.instant());
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CANNOT_CHECK_OUT);
        }
    }

    /** 마지막 활동 후 90분이 지난 사람들을 자동 체크아웃. 처리한 수를 돌려준다 */
    @Transactional
    public int checkOutInactive(Instant now) {
        return checkInRepository.checkOutInactive(
                CHECKOUT_ALLOWED, CheckInStatus.CHECKED_OUT, now.minus(INACTIVE_LIMIT), now);
    }

    private CheckIn findActive(Long userId) {
        return checkInRepository.findByUserIdAndCheckedOutAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CHECKED_IN));
    }
}
