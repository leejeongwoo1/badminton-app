package io.github.leejeongwoo1.badminton.auth;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.global.security.RateLimiter;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 로그인·회원가입 요청 횟수 제한 (비밀번호 대입, 계정 대량 생성 막기).
 * 체육관에서는 여러 명이 같은 와이파이(같은 IP)를 쓰므로 IP 기준은 넉넉하게 잡는다.
 */
@Component
public class AuthRateLimit {

    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(10);
    private static final Duration SIGNUP_WINDOW = Duration.ofHours(1);

    private final RateLimiter rateLimiter;
    private final int loginPerIp;
    private final int loginFailuresPerEmail;
    private final int signupPerIp;

    public AuthRateLimit(RateLimiter rateLimiter,
                         @Value("${rate-limit.login-per-ip:30}") int loginPerIp,
                         @Value("${rate-limit.login-failures-per-email:10}") int loginFailuresPerEmail,
                         @Value("${rate-limit.signup-per-ip:20}") int signupPerIp) {
        this.rateLimiter = rateLimiter;
        this.loginPerIp = loginPerIp;
        this.loginFailuresPerEmail = loginFailuresPerEmail;
        this.signupPerIp = signupPerIp;
    }

    /** 로그인 시도 전: IP당 10분에 30번, 한 계정이 10분에 10번 틀렸으면 그 계정은 잠시 막음 */
    public void beforeLogin(String ip, String email) {
        if (rateLimiter.isExhausted(emailKey(email), loginFailuresPerEmail)
                || !rateLimiter.tryAcquire("login-ip:" + ip, loginPerIp, LOGIN_WINDOW)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }

    /** 비밀번호가 틀렸을 때 */
    public void loginFailed(String email) {
        rateLimiter.tryAcquire(emailKey(email), loginFailuresPerEmail, LOGIN_WINDOW);
    }

    /** 앱에서 탈퇴할 때 비밀번호 확인 전: 한 사용자가 10분에 10번 틀렸으면 잠시 막음 (토큰을 가진 사람의 비밀번호 대입 막기) */
    public void beforePasswordConfirm(Long userId) {
        if (rateLimiter.isExhausted("confirm-user:" + userId, loginFailuresPerEmail)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }

    public void passwordConfirmFailed(Long userId) {
        rateLimiter.tryAcquire("confirm-user:" + userId, loginFailuresPerEmail, LOGIN_WINDOW);
    }

    /** 회원가입 시도 전: IP당 1시간에 20번 */
    public void beforeSignup(String ip) {
        if (!rateLimiter.tryAcquire("signup-ip:" + ip, signupPerIp, SIGNUP_WINDOW)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }

    private static String emailKey(String email) {
        return "login-email:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
    }
}
