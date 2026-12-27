package io.github.leejeongwoo1.badminton.user;

import io.github.leejeongwoo1.badminton.auth.AuthRateLimit;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.user.dto.DeleteAccountRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;

import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.user.dto.MyInfoResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AccountDeletionService accountDeletionService;
    private final AuthRateLimit authRateLimit;

    /** GET /api/v1/users/me : 내 정보 (성별·급수·MMR) */
    @GetMapping
    public ResponseEntity<MyInfoResponse> getMe(@CurrentUserId Long userId) {
        return ResponseEntity.ok(userService.getMe(userId));
    }

    /** DELETE /api/v1/users/me : 회원 탈퇴 (비밀번호 다시 입력, 체크인 중이면 409) */
    @DeleteMapping
    public ResponseEntity<Void> delete(@CurrentUserId Long userId, @Valid @RequestBody DeleteAccountRequest request) {
        authRateLimit.beforePasswordConfirm(userId);
        try {
            accountDeletionService.delete(userId, request.password());
        } catch (BusinessException e) {
            if (e.getErrorCode() == ErrorCode.WRONG_PASSWORD) {
                authRateLimit.passwordConfirmFailed(userId);
            }
            throw e;
        }
        return ResponseEntity.noContent().build();
    }
}
