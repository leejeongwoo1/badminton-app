package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateRequest;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymDetailResponse;
import io.github.leejeongwoo1.badminton.gym.dto.MyGymResponse;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.user.Role;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GymService {

    /** 중복 확인 범위: 위도·경도 ±0.0005도 (약 50m) */
    private static final BigDecimal DUPLICATE_RANGE = new BigDecimal("0.0005");

    /** 체크인 인정 반경(미터). 모든 체육관 같음 (신청자가 정하지 않는다, V8) */
    public static final int AUTH_RADIUS_M = 500;

    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final UserRepository userRepository;
    private final GymReviewRepository gymReviewRepository;
    private final ApplicationEventPublisher events;

    /** 체육관 등록 신청 (PENDING). ADMIN에게 푸시, 승인되면 목록에 나오고 신청자가 관리자가 된다 */
    @Transactional
    public GymCreateResponse register(Long userId, GymCreateRequest request) {
        // 1. 등록하는 사용자가 실제로 있는지 확인
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        // 2. 반경 약 50m 안에 이미 등록(승인)됐거나 신청 중인 체육관이 있는지 확인 (반려된 건 다시 신청 가능)
        boolean duplicated = gymRepository.existsByLatitudeBetweenAndLongitudeBetweenAndStatusIn(
                request.latitude().subtract(DUPLICATE_RANGE),
                request.latitude().add(DUPLICATE_RANGE),
                request.longitude().subtract(DUPLICATE_RANGE),
                request.longitude().add(DUPLICATE_RANGE),
                List.of(GymApprovalStatus.PENDING, GymApprovalStatus.APPROVED)
        );
        if (duplicated) {
            throw new BusinessException(ErrorCode.DUPLICATE_GYM);
        }

        // 3. 체육관 저장 (승인 대기)
        Gym gym = gymRepository.save(Gym.apply(
                request.name(), request.address(),
                request.latitude(), request.longitude(),
                AUTH_RADIUS_M, request.openTime(), request.closeTime(),
                PhoneNumber.normalize(request.phone()), userId
        ));

        // 4. 코트를 1번부터 courtCount번까지 만든다 (관리자 등록은 승인될 때)
        for (int number = 1; number <= request.courtCount(); number++) {
            courtRepository.save(Court.create(gym, number));
        }

        // 5. ADMIN에게 알림 (커밋 후 발송)
        List<Long> admins = userRepository.findIdsByRole(Role.ADMIN);
        if (!admins.isEmpty()) {
            events.publishEvent(PushEvent.of(admins, PushType.GYM_APPLIED,
                    "새 체육관 등록 신청: " + gym.getName(), null));
        }

        return GymCreateResponse.of(gym, request.courtCount());
    }

    /** 체육관 조회 (승인된 체육관만, 대기·반려는 없는 것처럼 404) */
    @Transactional(readOnly = true)
    public GymDetailResponse getGym(Long gymId) {
        Gym gym = gymRepository.findByIdAndStatus(gymId, GymApprovalStatus.APPROVED)
                .orElseThrow(() -> new BusinessException(ErrorCode.GYM_NOT_FOUND));
        List<Court> courts = courtRepository.findByGymIdOrderByCourtNumber(gymId);
        return GymDetailResponse.from(gym, courts);
    }

    /** 내가 신청한 체육관 (최근 신청부터): 상태와 마지막 처리(반려 사유) */
    @Transactional(readOnly = true)
    public List<MyGymResponse> myGyms(Long userId) {
        List<Gym> gyms = gymRepository.findByCreatedByOrderByCreatedAtDescIdDesc(userId);
        if (gyms.isEmpty()) {
            return List.of();
        }
        Map<Long, GymReview> last = new HashMap<>();
        for (GymReview r : gymReviewRepository.findByGymIdInOrderByReviewedAtDescIdDesc(
                gyms.stream().map(Gym::getId).toList())) {
            last.putIfAbsent(r.getGymId(), r);
        }
        return gyms.stream().map(g -> {
            GymReview r = last.get(g.getId());
            return new MyGymResponse(g.getId(), g.getName(), g.getAddress(), g.getStatus(), g.getCreatedAt(),
                    r == null ? null : r.getReason(), r == null ? null : r.getReviewedAt());
        }).toList();
    }
}
