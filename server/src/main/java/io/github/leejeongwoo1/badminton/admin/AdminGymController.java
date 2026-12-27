package io.github.leejeongwoo1.badminton.admin;

import io.github.leejeongwoo1.badminton.admin.dto.AdminGymResponse;
import io.github.leejeongwoo1.badminton.admin.dto.GymReviewResponse;
import io.github.leejeongwoo1.badminton.admin.dto.RejectGymRequest;
import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 체육관 승인 (ADMIN만, 아니면 403 NOT_ADMIN). 관리자 화면은 앱 안에만 있다 */
@RestController
@RequestMapping("/api/v1/admin/gyms")
@RequiredArgsConstructor
public class AdminGymController {

    private final AdminGymService adminGymService;

    /** GET /api/v1/admin/gyms?status=PENDING : 상태별 체육관 (기본 PENDING) */
    @GetMapping
    public ResponseEntity<List<AdminGymResponse>> list(
            @CurrentUserId Long userId,
            @RequestParam(defaultValue = "PENDING") GymApprovalStatus status) {
        return ResponseEntity.ok(adminGymService.list(userId, status));
    }

    /** POST /api/v1/admin/gyms/{gymId}/approve : 승인 (PENDING일 때만, 아니면 409) */
    @PostMapping("/{gymId}/approve")
    public ResponseEntity<GymReviewResponse> approve(@CurrentUserId Long userId, @PathVariable Long gymId) {
        return ResponseEntity.ok(adminGymService.approve(userId, gymId));
    }

    /** POST /api/v1/admin/gyms/{gymId}/reject : 반려 (사유 필수, PENDING일 때만) */
    @PostMapping("/{gymId}/reject")
    public ResponseEntity<GymReviewResponse> reject(
            @CurrentUserId Long userId, @PathVariable Long gymId, @Valid @RequestBody RejectGymRequest request) {
        return ResponseEntity.ok(adminGymService.reject(userId, gymId, request.reason()));
    }
}
