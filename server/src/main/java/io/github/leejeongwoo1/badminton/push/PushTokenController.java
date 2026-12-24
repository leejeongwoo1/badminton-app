package io.github.leejeongwoo1.badminton.push;

import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.push.dto.PushTokenRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class PushTokenController {

    private final PushTokenService pushTokenService;

    /** PUT /api/v1/users/me/push-token : 푸시 토큰 등록 (앱 실행 시마다) */
    @PutMapping("/push-token")
    public ResponseEntity<Void> register(@CurrentUserId Long userId, @Valid @RequestBody PushTokenRequest request) {
        pushTokenService.register(userId, request.fcmToken());
        return ResponseEntity.noContent().build();
    }
}
