package io.github.leejeongwoo1.badminton.support;

import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import java.math.BigDecimal;
import java.time.LocalTime;

/** 테스트용: 이미 승인된 체육관 (신청 → 승인을 한 번에). 승인 흐름 자체는 AdminGymApiTest에서 */
public final class TestGyms {

    public static final String PHONE = "02-123-4567";

    private TestGyms() {
    }

    public static Gym saveApproved(GymRepository gymRepository, String name, String address,
                                   BigDecimal latitude, BigDecimal longitude, int authRadiusM,
                                   LocalTime open, LocalTime close, Long ownerId) {
        Gym gym = gymRepository.save(Gym.apply(name, address, latitude, longitude, authRadiusM, open, close,
                PHONE, ownerId));
        gymRepository.changeStatus(gym.getId(), GymApprovalStatus.PENDING, GymApprovalStatus.APPROVED);
        return gym;
    }
}
