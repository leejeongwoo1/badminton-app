package io.github.leejeongwoo1.badminton.auth;

import io.github.leejeongwoo1.badminton.auth.dto.LoginRequest;
import io.github.leejeongwoo1.badminton.auth.dto.RefreshRequest;
import io.github.leejeongwoo1.badminton.auth.dto.TokenResponse;
import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.user.UserService;
import io.github.leejeongwoo1.badminton.user.dto.SignupRequest;
import io.github.leejeongwoo1.badminton.user.dto.SignupResponse;
import jakarta.validation.Valid;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.global.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final AuthService authService;
    private final AuthRateLimit authRateLimit;
    private final ClientIpResolver clientIpResolver;

    /** POST /api/v1/auth/signup : 회원가입 (토큰 불필요) */
    @PostMapping("/signup")
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http) {
        authRateLimit.beforeSignup(clientIpResolver.resolve(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.signup(request));
    }

    /** POST /api/v1/auth/login : 로그인 (토큰 불필요) */
    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        authRateLimit.beforeLogin(clientIpResolver.resolve(http), request.email());
        try {
            return ResponseEntity.ok(authService.login(request));
        } catch (BusinessException e) {
            if (e.getErrorCode() == ErrorCode.INVALID_CREDENTIALS) {
                authRateLimit.loginFailed(request.email());
            }
            throw e;
        }
    }

    /** POST /api/v1/auth/refresh : 토큰 재발급 (토큰 불필요, refresh 토큰을 본문으로) */
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refresh(request.refreshToken()));
    }

    /** POST /api/v1/auth/logout : 로그아웃 (access 토큰 필요) */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CurrentUserId Long userId) {
        authService.logout(userId);
        return ResponseEntity.noContent().build();
    }
}
