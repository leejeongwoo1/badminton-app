package io.github.leejeongwoo1.badminton.global.security;

import io.github.leejeongwoo1.badminton.user.UserRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * access 토큰의 사용자가 지금도 있는지(탈퇴하지 않았는지) 확인. 아니면 401.
 * 탈퇴해도 이미 받은 access 토큰은 최대 30분 유효하므로, 요청마다 DB에서 확인한다 (기본키 조회 1번).
 */
public class ActiveUserTokenValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error INACTIVE_USER =
            new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "탈퇴했거나 없는 사용자의 토큰", null);

    private final UserRepository userRepository;

    public ActiveUserTokenValidator(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        try {
            Long userId = Long.valueOf(token.getSubject());
            return userRepository.existsByIdAndDeletedAtIsNull(userId)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(INACTIVE_USER);
        } catch (NumberFormatException e) {
            return OAuth2TokenValidatorResult.failure(INACTIVE_USER);
        }
    }
}
