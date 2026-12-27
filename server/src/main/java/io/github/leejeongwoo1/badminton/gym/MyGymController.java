package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.gym.dto.MyGymResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내가 신청한 체육관 (승인 대기·승인·반려). 승인 전 체육관은 신청자만 여기서 볼 수 있다 */
@RestController
@RequiredArgsConstructor
public class MyGymController {

    private final GymService gymService;

    /** GET /api/v1/users/me/gyms : 최근 신청부터 */
    @GetMapping("/api/v1/users/me/gyms")
    public ResponseEntity<List<MyGymResponse>> myGyms(@CurrentUserId Long userId) {
        return ResponseEntity.ok(gymService.myGyms(userId));
    }
}
