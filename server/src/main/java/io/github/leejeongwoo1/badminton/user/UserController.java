package io.github.leejeongwoo1.badminton.user;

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

    /** GET /api/v1/users/me : 내 정보 (성별·급수·MMR) */
    @GetMapping
    public ResponseEntity<MyInfoResponse> getMe(@CurrentUserId Long userId) {
        return ResponseEntity.ok(userService.getMe(userId));
    }
}
