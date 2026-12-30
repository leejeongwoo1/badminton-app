package io.github.leejeongwoo1.badminton.checkin;

import io.github.leejeongwoo1.badminton.support.TestGyms;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.dto.CheckInRequest;
import io.github.leejeongwoo1.badminton.checkin.dto.CheckInResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class CheckInServiceTest {

    @Autowired CheckInService checkInService;
    @Autowired UserRepository userRepository;
    @Autowired GymRepository gymRepository;

    Long userId;
    Long gymId;

    // 부산 앞바다 좌표 (다른 테스트·수동 데이터와 겹치지 않게)
    static final CheckInRequest AT_GYM = new CheckInRequest(new BigDecimal("35.100000"), new BigDecimal("129.200000"));
    static final CheckInRequest FAR_AWAY = new CheckInRequest(new BigDecimal("35.110000"), new BigDecimal("129.200000"));

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        userId = userRepository.save(User.create(
                "checkin-" + suffix + "@test.com", "hash", "체크인" + suffix, Gender.MALE, Grade.C, 1995)).getId();
        // 00:00 ~ 00:00 = 24시간 운영 (테스트를 실행하는 시각과 무관하게)
        gymId = TestGyms.saveApproved(gymRepository, "체크인테스트체육관", "부산",
                AT_GYM.latitude(), AT_GYM.longitude(), 100,
                LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, userId).getId();
    }

    @Test
    void 체육관_반경_안에서_체크인하면_휴식_상태가_된다() {
        CheckInResponse response = checkInService.checkIn(userId, gymId, AT_GYM);

        assertThat(response.status()).isEqualTo(CheckInStatus.RESTING);
        assertThat(checkInService.getCurrent(userId).checkInId()).isEqualTo(response.checkInId());
    }

    @Test
    void 반경_밖에서는_OUT_OF_RANGE() {
        assertThatThrownBy(() -> checkInService.checkIn(userId, gymId, FAR_AWAY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.OUT_OF_RANGE);
    }

    @Test
    void 이미_체크인했으면_ALREADY_CHECKED_IN() {
        checkInService.checkIn(userId, gymId, AT_GYM);

        assertThatThrownBy(() -> checkInService.checkIn(userId, gymId, AT_GYM))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.ALREADY_CHECKED_IN);
    }

    @Test
    void 체크아웃하면_다시_체크인할_수_있다() {
        checkInService.checkIn(userId, gymId, AT_GYM);
        checkInService.checkOut(userId);

        assertThatThrownBy(() -> checkInService.getCurrent(userId))
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_CHECKED_IN);
        assertThat(checkInService.checkIn(userId, gymId, AT_GYM).status()).isEqualTo(CheckInStatus.RESTING);
    }

    @Test
    void 마지막_활동_후_90분이_지나면_자동_체크아웃() {
        checkInService.checkIn(userId, gymId, AT_GYM);

        int count = checkInService.checkOutInactive(Instant.now().plus(Duration.ofMinutes(91)));

        assertThat(count).isGreaterThanOrEqualTo(1);
        assertThatThrownBy(() -> checkInService.getCurrent(userId))
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_CHECKED_IN);
    }

    @Test
    void 아직_90분이_안_됐으면_자동_체크아웃되지_않는다() {
        checkInService.checkIn(userId, gymId, AT_GYM);

        checkInService.checkOutInactive(Instant.now().plus(Duration.ofMinutes(89)));

        assertThat(checkInService.getCurrent(userId).status()).isEqualTo(CheckInStatus.RESTING);
    }
}
