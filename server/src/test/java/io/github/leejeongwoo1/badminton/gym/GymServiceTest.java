package io.github.leejeongwoo1.badminton.gym;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateRequest;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateResponse;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class GymServiceTest {

    @Autowired GymService gymService;
    @Autowired UserRepository userRepository;
    @Autowired CourtRepository courtRepository;
    @Autowired GymManagerRepository gymManagerRepository;
    @Autowired GymRepository gymRepository;

    Long userId;

    /** 각 테스트가 시작하기 전에 매번 실행: 체육관을 등록할 사용자를 하나 만든다 */
    @BeforeEach
    void setUp() {
        User user = userRepository.save(
                User.create("gym-test@test.com", "hash", "체육관테스터", Gender.MALE, Grade.C, 1995));
        userId = user.getId();
    }

    /** 테스트용 등록 요청을 만드는 도우미 (위치만 바꿔가며 쓰기 위해) */
    GymCreateRequest requestAt(String latitude, String longitude) {
        return new GymCreateRequest(
                "테스트체육관", "제주시",
                new BigDecimal(latitude), new BigDecimal(longitude),
                LocalTime.of(6, 0), LocalTime.of(22, 0), 6, "064-123-4567");
    }

    @Test
    void 체육관을_등록하면_승인_대기로_저장되고_코트가_courtCount개_생긴다_관리자는_승인될_때() {
        // 실행
        GymCreateResponse response = gymService.register(userId, requestAt("33.4500", "126.5700"));

        // 검증 1: 코트가 1번부터 6번까지 생겼나
        assertThat(courtRepository.findByGymIdOrderByCourtNumber(response.gymId()))
                .extracting(Court::getCourtNumber)
                .containsExactly(1, 2, 3, 4, 5, 6);

        // 검증 2: 승인 대기, 대표번호 저장, 반경 500m 고정, 아직 관리자 아님
        Gym gym = gymRepository.findById(response.gymId()).orElseThrow();
        assertThat(gym.getStatus()).isEqualTo(GymApprovalStatus.PENDING);
        assertThat(gym.getPhone()).isEqualTo("064-123-4567");
        assertThat(gym.getAuthRadiusM()).isEqualTo(500); // 반경은 신청자가 정하지 않고 고정
        assertThat(gymManagerRepository.existsById(new GymManagerId(userId, response.gymId())))
                .isFalse();
    }

    @Test
    void 대표번호는_하이픈_없이_보내도_하이픈을_넣어_저장한다() {
        GymCreateRequest request = new GymCreateRequest(
                "번호체육관", "제주시", new BigDecimal("33.4700"), new BigDecimal("126.5900"),
                LocalTime.of(6, 0), LocalTime.of(22, 0), 2, "0641234567");

        GymCreateResponse response = gymService.register(userId, request);

        assertThat(gymRepository.findById(response.gymId()).orElseThrow().getPhone()).isEqualTo("064-123-4567");
    }

    @Test
    void 반려된_체육관_자리에는_다시_신청할_수_있다() {
        GymCreateResponse first = gymService.register(userId, requestAt("33.4600", "126.5800"));
        gymRepository.changeStatus(first.gymId(), GymApprovalStatus.PENDING, GymApprovalStatus.REJECTED);

        GymCreateResponse again = gymService.register(userId, requestAt("33.4600", "126.5800"));
        assertThat(again.gymId()).isNotEqualTo(first.gymId());
    }

    @Test
    void 반경_50m_안에_또_등록하면_DUPLICATE_GYM() {
        // 준비: 먼저 하나 등록
        gymService.register(userId, requestAt("33.4500", "126.5700"));

        // 실행 + 검증: 아주 가까운 곳에 또 등록하면 에러
        assertThatThrownBy(() -> gymService.register(userId, requestAt("33.4502", "126.5701")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.DUPLICATE_GYM);
    }

    @Test
    void 없는_사용자가_등록하면_USER_NOT_FOUND() {
        assertThatThrownBy(() -> gymService.register(999999L, requestAt("33.5000", "126.6000")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }
}