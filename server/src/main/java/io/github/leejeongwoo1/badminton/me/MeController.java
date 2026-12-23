package io.github.leejeongwoo1.badminton.me;

import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.me.dto.MeCurrentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class MeController {

    private final MeService meService;

    /** GET /api/v1/me/current : 앱 메인 화면용 내 현재 상황 (체크인 안 했으면 모두 null) */
    @GetMapping("/current")
    public ResponseEntity<MeCurrentResponse> getCurrent(@CurrentUserId Long userId) {
        return ResponseEntity.ok(meService.getCurrent(userId));
    }
}
