package io.github.leejeongwoo1.badminton.checkin;

import io.github.leejeongwoo1.badminton.checkin.dto.CheckInRequest;
import io.github.leejeongwoo1.badminton.checkin.dto.CheckInResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CheckInController {

    private final CheckInService checkInService;

    /** POST /api/v1/gyms/{gymId}/check-ins : 체크인 */
    @PostMapping("/gyms/{gymId}/check-ins")
    public ResponseEntity<CheckInResponse> checkIn(
            @RequestHeader("X-User-Id") Long userId,
            @PathVariable Long gymId,
            @Valid @RequestBody CheckInRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(checkInService.checkIn(userId, gymId, request));
    }

    /** GET /api/v1/check-ins/current : 내 현재 체크인 */
    @GetMapping("/check-ins/current")
    public ResponseEntity<CheckInResponse> getCurrent(@RequestHeader("X-User-Id") Long userId) {
        return ResponseEntity.ok(checkInService.getCurrent(userId));
    }

    /** DELETE /api/v1/check-ins/current : 체크아웃 */
    @DeleteMapping("/check-ins/current")
    public ResponseEntity<Void> checkOut(@RequestHeader("X-User-Id") Long userId) {
        checkInService.checkOut(userId);
        return ResponseEntity.noContent().build();
    }
}
