package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.gym.dto.GymCreateRequest;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymDetailResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/gyms")
@RequiredArgsConstructor
public class GymController {

    private final GymService gymService;

    /** POST /api/v1/gyms : 체육관 등록 */
    @PostMapping
    public ResponseEntity<GymCreateResponse> register(
            @RequestHeader("X-User-Id") Long userId,       // 임시: 로그인을 만들면 바꿀 부분
            @Valid @RequestBody GymCreateRequest request) {
        GymCreateResponse response = gymService.register(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** GET /api/v1/gyms/{gymId} : 체육관 조회 */
    @GetMapping("/{gymId}")
    public ResponseEntity<GymDetailResponse> getGym(@PathVariable Long gymId) {
        return ResponseEntity.ok(gymService.getGym(gymId));
    }
}
