package io.github.leejeongwoo1.badminton.push;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.leejeongwoo1.badminton.auth.AuthService;
import io.github.leejeongwoo1.badminton.auth.dto.LoginRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class PushTokenServiceTest {

    @Autowired PushTokenService pushTokenService;
    @Autowired PushTokenRepository pushTokenRepository;
    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    Long alice;
    Long bob;
    String aliceEmail;

    @BeforeEach
    void setUp() {
        aliceEmail = "push-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
        alice = save(aliceEmail);
        bob = save("push-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com");
    }

    Long save(String email) {
        return userRepository.save(User.create(email, passwordEncoder.encode("password123"),
                "푸시" + UUID.randomUUID().toString().substring(0, 8), Gender.MALE, Grade.C, 1995)).getId();
    }

    String tokenOf(Long userId) {
        return pushTokenRepository.findById(userId).map(PushToken::getToken).orElse(null);
    }

    static String token() {
        return "fcm-test-" + UUID.randomUUID();
    }

    @Test
    void 등록하면_저장되고_다시_등록하면_새_토큰으로_바뀐다() {
        String first = token();
        String second = token();

        pushTokenService.register(alice, first);
        assertThat(tokenOf(alice)).isEqualTo(first);

        pushTokenService.register(alice, second);
        assertThat(tokenOf(alice)).isEqualTo(second);
    }

    @Test
    void 같은_폰으로_다른_계정이_등록하면_토큰이_그_계정으로_옮겨간다() {
        String phone = token();
        pushTokenService.register(alice, phone);

        pushTokenService.register(bob, phone);

        assertThat(tokenOf(alice)).isNull();
        assertThat(tokenOf(bob)).isEqualTo(phone);
    }

    @Test
    void 로그인과_로그아웃하면_토큰이_지워진다() {
        pushTokenService.register(alice, token());
        authService.login(new LoginRequest(aliceEmail, "password123"));   // 새 기기 로그인 → 이전 기기로 안 보냄
        assertThat(tokenOf(alice)).isNull();

        pushTokenService.register(alice, token());
        authService.logout(alice);
        assertThat(tokenOf(alice)).isNull();
    }
}
