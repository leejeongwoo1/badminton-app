package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.support.TestGyms;
import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.dto.CheckInRequest;
import io.github.leejeongwoo1.badminton.gym.Court;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.test.context.TestComponent;

/** 매칭 테스트용 데이터: 24시간 체육관 + 체크인한 사용자 (이메일·닉네임은 UUID로 겹치지 않게) */
@TestComponent
@RequiredArgsConstructor
public class MatchingTestFixture {

    // 제주 앞바다 좌표 (다른 테스트·수동 데이터와 겹치지 않게)
    public static final CheckInRequest AT_GYM =
            new CheckInRequest(new BigDecimal("33.300000"), new BigDecimal("126.900000"));

    private final UserRepository userRepository;
    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final CheckInService checkInService;

    public Long gym(int courtCount) {
        Long ownerId = user(Gender.MALE, Grade.C);
        Gym gym = TestGyms.saveApproved(gymRepository, "매칭테스트체육관", "제주",
                AT_GYM.latitude(), AT_GYM.longitude(), 100, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, ownerId);
        for (int n = 1; n <= courtCount; n++) {
            courtRepository.save(Court.create(gym, n));
        }
        return gym.getId();
    }

    public Long user(Gender gender, Grade grade) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.create("match-" + suffix + "@test.com", "hash", "매칭" + suffix, gender, grade, 1995))
                .getId();
    }

    /** 가입 + 체크인한 사용자 */
    public Long checkedIn(Long gymId, Gender gender, Grade grade) {
        Long userId = user(gender, grade);
        checkInService.checkIn(userId, gymId, AT_GYM);
        return userId;
    }
}
