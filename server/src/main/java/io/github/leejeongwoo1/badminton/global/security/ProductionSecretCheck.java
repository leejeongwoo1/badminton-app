package io.github.leejeongwoo1.badminton.global.security;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 운영(prod 프로필)에서 JWT 키가 저장소에 공개된 로컬 기본값이면 서버를 시작하지 않는다.
 * (application-prod.properties는 JWT_SECRET이 없으면 시작 실패, 여기서는 값이 기본값과 같은 경우까지 막음)
 */
@Component
@Profile("prod")
public class ProductionSecretCheck {

    public ProductionSecretCheck(JwtProperties jwtProperties) {
        verify(jwtProperties);
    }

    static void verify(JwtProperties jwtProperties) {
        if (JwtProperties.LOCAL_DEV_SECRET.equals(jwtProperties.secret().trim())) {
            throw new IllegalStateException(
                    "운영 환경에서 JWT_SECRET이 로컬 개발용 기본값입니다. 무작위 값으로 바꾸세요 (docs/배포.md).");
        }
    }
}
