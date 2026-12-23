package io.github.leejeongwoo1.badminton.auth;

import io.github.leejeongwoo1.badminton.auth.dto.LoginRequest;
import io.github.leejeongwoo1.badminton.auth.dto.TokenResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.global.security.JwtProperties;
import io.github.leejeongwoo1.badminton.push.PushTokenService;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인 / 토큰 재발급 / 로그아웃.
 * - access 토큰(30분): API 호출용 JWT. 서버는 서명·만료만 확인한다(DB 조회 없음)
 * - refresh 토큰(14일): access 재발급용. DB에 1개만 저장(한 기기 로그인), 쓸 때마다 새 것으로 교체(1회용)
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokenIssuer;
    private final JwtProperties jwtProperties;
    private final PushTokenService pushTokenService;
    private final Clock clock;

    @Transactional
    public TokenResponse login(LoginRequest request) {
        // 이메일이 없는 경우와 비밀번호가 틀린 경우를 같은 에러로 → 어느 쪽이 틀렸는지 알려주지 않는다
        User user = userRepository.findByEmail(request.email())
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        Instant now = clock.instant();
        String refreshToken = RefreshTokenGenerator.generate();
        // 이전 기기의 refresh 토큰은 여기서 덮어써져 더 이상 쓸 수 없다
        refreshTokenRepository.upsert(user.getId(), RefreshTokenGenerator.hash(refreshToken),
                now.plus(jwtProperties.refreshTokenTtl()), now);
        // 이전 기기로 푸시가 가지 않게 토큰도 지운다 (새 기기가 앱 실행 시 PUT /users/me/push-token으로 등록)
        pushTokenService.remove(user.getId());
        return new TokenResponse(accessTokenIssuer.issue(user.getId()), refreshToken);
    }

    @Transactional
    public TokenResponse refresh(String refreshToken) {
        String oldHash = RefreshTokenGenerator.hash(refreshToken);
        Long userId = refreshTokenRepository.findByTokenHash(oldHash)
                .map(RefreshToken::getUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));

        Instant now = clock.instant();
        String newToken = RefreshTokenGenerator.generate();
        int updated = refreshTokenRepository.rotate(oldHash, RefreshTokenGenerator.hash(newToken),
                now.plus(jwtProperties.refreshTokenTtl()), now);
        if (updated == 0) {
            // 만료됐거나, 동시에 들어온 다른 요청이 먼저 교체함
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        return new TokenResponse(accessTokenIssuer.issue(userId), newToken);
    }

    /** 이미 로그아웃된 상태여도 성공으로 처리 (여러 번 눌러도 같은 결과) */
    @Transactional
    public void logout(Long userId) {
        refreshTokenRepository.deleteByUserId(userId);
        pushTokenService.remove(userId);
    }
}
