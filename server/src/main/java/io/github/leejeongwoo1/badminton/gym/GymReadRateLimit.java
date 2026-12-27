package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.global.security.ClientIpResolver;
import io.github.leejeongwoo1.badminton.global.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * 토큰 없이 하는 체육관 조회(둘러보기)의 횟수 제한. 로그인한 사용자는 제한하지 않는다.
 * 체육관에서는 여러 명이 같은 와이파이(같은 IP)를 쓰므로 넉넉하게 잡는다 (기본 IP당 1분에 120번).
 */
@Component
public class GymReadRateLimit {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final int perIp;

    public GymReadRateLimit(RateLimiter rateLimiter, ClientIpResolver clientIpResolver,
                            @Value("${rate-limit.public-gym-read-per-ip:120}") int perIp) {
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.perIp = perIp;
    }

    public void check(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken && auth.isAuthenticated()) {
            return;
        }
        if (!rateLimiter.tryAcquire("gym-read-ip:" + clientIpResolver.resolve(request), perIp, WINDOW)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }
}
