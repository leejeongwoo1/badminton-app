package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateRequest;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymDetailResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymStatusResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymSummaryResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/gyms")
@RequiredArgsConstructor
public class GymController {

    private final GymService gymService;
    private final GymQueryService gymQueryService;
    private final GymReadRateLimit gymReadRateLimit;

    /**
     * GET /api/v1/gyms : 체육관 목록
     * - lat, lng (+ radiusKm, 기본 5km, sort = distance(기본)|people): 지금 운영 중인 주변 체육관
     * - query: 이름 검색 (위치 없이도 가능, lat·lng를 같이 주면 거리도 채움)
     * 체육관 조회 3개는 토큰 없이도 된다 (로그인 전 둘러보기, 토큰이 없으면 IP당 횟수 제한)
     */
    @GetMapping
    public ResponseEntity<List<GymSummaryResponse>> list(
            HttpServletRequest http,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String sort) {
        gymReadRateLimit.check(http);
        boolean hasLocation = lat != null && lng != null;
        if ((lat == null) != (lng == null) || (hasLocation && (Math.abs(lat) > 90 || Math.abs(lng) > 180))) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (query != null && !query.isBlank()) {
            if (query.trim().length() > 50) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST);
            }
            return ResponseEntity.ok(gymQueryService.search(query, lat, lng));
        }
        double radius = radiusKm == null ? GymQueryService.DEFAULT_RADIUS_KM : radiusKm;
        if (!hasLocation || radius <= 0 || radius > GymQueryService.MAX_RADIUS_KM) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        GymSort order = sort == null ? GymSort.DISTANCE
                : GymSort.parse(sort).orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REQUEST));
        return ResponseEntity.ok(gymQueryService.findNearby(lat, lng, radius, order));
    }

    /** POST /api/v1/gyms : 체육관 등록 */
    @PostMapping
    public ResponseEntity<GymCreateResponse> register(
            @CurrentUserId Long userId,
            @Valid @RequestBody GymCreateRequest request) {
        GymCreateResponse response = gymService.register(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** GET /api/v1/gyms/{gymId} : 체육관 조회 */
    @GetMapping("/{gymId}")
    public ResponseEntity<GymDetailResponse> getGym(HttpServletRequest http, @PathVariable Long gymId) {
        gymReadRateLimit.check(http);
        return ResponseEntity.ok(gymService.getGym(gymId));
    }

    /** GET /api/v1/gyms/{gymId}/status : 체육관 현황 (체크인 인원, 대기 인원, 코트 상태). 이 체육관에 체크인한 사람에게만 코트별 참가자 */
    @GetMapping("/{gymId}/status")
    public ResponseEntity<GymStatusResponse> getStatus(HttpServletRequest http, @PathVariable Long gymId,
                                                       @CurrentUserId(required = false) Long userId) {
        gymReadRateLimit.check(http);
        return ResponseEntity.ok(gymQueryService.getStatus(gymId, userId));
    }
}
