package io.github.leejeongwoo1.badminton.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.auth.dto.LoginRequest;
import io.github.leejeongwoo1.badminton.auth.dto.TokenResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class AuthServiceTest {

    static final String PASSWORD = "password123";

    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtDecoder jwtDecoder;

    Long userId;
    String email;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        email = "auth-" + suffix + "@test.com";
        userId = userRepository.save(User.create(
                email, passwordEncoder.encode(PASSWORD), "인증" + suffix, Gender.MALE, Grade.C, 1995)).getId();
    }

    @Test
    void 로그인하면_사용자_번호가_담긴_access_토큰과_refresh_토큰을_준다() {
        TokenResponse tokens = authService.login(new LoginRequest(email, PASSWORD));

        Jwt jwt = jwtDecoder.decode(tokens.accessToken());
        assertThat(jwt.getSubject()).isEqualTo(String.valueOf(userId));
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(30));
        assertThat(tokens.refreshToken()).isNotBlank();
    }

    @Test
    void 비밀번호가_틀리거나_없는_이메일이면_INVALID_CREDENTIALS() {
        assertThatThrownBy(() -> authService.login(new LoginRequest(email, "wrong-password")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> authService.login(new LoginRequest("no-" + email, PASSWORD)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void 재발급하면_새_토큰을_주고_이전_refresh_토큰은_다시_못_쓴다() {
        TokenResponse first = authService.login(new LoginRequest(email, PASSWORD));

        TokenResponse second = authService.refresh(first.refreshToken());

        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(jwtDecoder.decode(second.accessToken()).getSubject()).isEqualTo(String.valueOf(userId));
        assertThatThrownBy(() -> authService.refresh(first.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
        // 새 토큰은 계속 쓸 수 있다
        assertThat(authService.refresh(second.refreshToken()).refreshToken()).isNotBlank();
    }

    @Test
    void 다른_기기에서_로그인하면_이전_기기의_refresh_토큰은_무효() {
        TokenResponse phoneA = authService.login(new LoginRequest(email, PASSWORD));
        TokenResponse phoneB = authService.login(new LoginRequest(email, PASSWORD));

        assertThatThrownBy(() -> authService.refresh(phoneA.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
        assertThat(authService.refresh(phoneB.refreshToken()).refreshToken()).isNotBlank();
    }

    @Test
    void 로그아웃하면_refresh_토큰을_못_쓴다() {
        TokenResponse tokens = authService.login(new LoginRequest(email, PASSWORD));

        authService.logout(userId);
        authService.logout(userId);   // 두 번 해도 에러 없음

        assertThatThrownBy(() -> authService.refresh(tokens.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    @Test
    void 만료된_refresh_토큰은_INVALID_REFRESH_TOKEN() {
        String token = RefreshTokenGenerator.generate();
        Instant past = Instant.now().minus(Duration.ofDays(15));
        refreshTokenRepository.upsert(userId, RefreshTokenGenerator.hash(token), past.plus(Duration.ofDays(14)), past);

        assertThatThrownBy(() -> authService.refresh(token))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    @Test
    void 모르는_refresh_토큰은_INVALID_REFRESH_TOKEN() {
        assertThatThrownBy(() -> authService.refresh("not-a-real-token"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN);
    }
}
