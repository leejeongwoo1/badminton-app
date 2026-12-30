package io.github.leejeongwoo1.badminton.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.user.dto.SignupRequest;
import io.github.leejeongwoo1.badminton.user.dto.SignupResponse;
import java.time.Clock;
import java.time.Year;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * 실제 DB(Testcontainers의 PostgreSQL)에 붙여서 테스트한다.
 * @Transactional: 테스트가 끝나면 넣은 데이터를 롤백해서 DB를 깨끗하게 유지한다.
 */
@SpringBootTest
@Transactional
class UserServiceTest {

    @Autowired
    UserService userService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    Clock clock;

    @Test
    void 회원가입하면_급수에_맞는_초기_MMR이_정해지고_비밀번호는_암호화된다() {
        SignupResponse response = userService.signup(
                new SignupRequest("a@test.com", "password123", "testname", Gender.MALE, Grade.C, 1995));

        assertThat(response.mmr()).isEqualTo(1200);

        User saved = userRepository.findById(response.userId()).orElseThrow();
        assertThat(saved.getPasswordHash()).isNotEqualTo("password123");
        assertThat(saved.getBirthYear()).isEqualTo(1995);
    }

    @Test
    void 출생연도가_범위_밖이면_400_INVALID_REQUEST() {
        int tooYoung = Year.now(clock).getValue() - UserService.MIN_AGE + 1;
        for (int birthYear : new int[] {UserService.MIN_BIRTH_YEAR - 1, tooYoung}) {
            assertThatThrownBy(() -> userService.signup(new SignupRequest(
                    "by" + birthYear + "@test.com", "password123", "출생" + birthYear, Gender.MALE, Grade.C, birthYear)))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ErrorCode.INVALID_REQUEST);
        }
        // 경계값은 된다
        userService.signup(new SignupRequest("by-min@test.com", "password123", "출생최소", Gender.MALE, Grade.C,
                UserService.MIN_BIRTH_YEAR));
        userService.signup(new SignupRequest("by-max@test.com", "password123", "출생최대", Gender.MALE, Grade.C,
                tooYoung - 1));
    }

    @Test
    void 같은_이메일로_가입하면_409_DUPLICATE_EMAIL() {
        userService.signup(new SignupRequest("dup@test.com", "password123", "닉네임1", Gender.MALE, Grade.D, 1995));

        assertThatThrownBy(() -> userService.signup(
                new SignupRequest("dup@test.com", "password123", "닉네임2", Gender.FEMALE, Grade.B, 1995)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.DUPLICATE_EMAIL);
    }

    @Test
    void 개발용_봇_도메인_이메일로는_가입할_수_없다() {
        assertThatThrownBy(() -> userService.signup(
                new SignupRequest("someone@Bot.Local", "password123", "봇흉내", Gender.MALE, Grade.C, 1995)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.RESERVED_EMAIL);
    }
}
