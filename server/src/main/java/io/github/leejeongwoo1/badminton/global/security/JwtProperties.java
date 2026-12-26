package io.github.leejeongwoo1.badminton.global.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.properties의 jwt.* 값 (jwt.secret, jwt.access-token-ttl, jwt.refresh-token-ttl)
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

    /** application.properties에 적힌 로컬 개발용 기본값. 저장소에 공개돼 있으므로 운영에서 쓰면 누구나 토큰을 위조할 수 있다 */
    public static final String LOCAL_DEV_SECRET = "local-dev-only-secret-change-me-in-production-0123456789";

    public JwtProperties {
        // HS256은 키가 256비트(32바이트) 이상이어야 안전하다
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("jwt.secret은 32바이트 이상이어야 합니다.");
        }
    }
}
