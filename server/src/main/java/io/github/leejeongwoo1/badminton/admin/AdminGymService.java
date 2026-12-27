package io.github.leejeongwoo1.badminton.admin;

import io.github.leejeongwoo1.badminton.admin.dto.AdminGymResponse;
import io.github.leejeongwoo1.badminton.admin.dto.GymReviewResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import io.github.leejeongwoo1.badminton.gym.GymCount;
import io.github.leejeongwoo1.badminton.gym.GymManager;
import io.github.leejeongwoo1.badminton.gym.GymManagerRepository;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.gym.GymReview;
import io.github.leejeongwoo1.badminton.gym.GymReviewRepository;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 체육관 승인·반려 (ADMIN만). 상태는 PENDING일 때만 조건부 UPDATE로 바꾼다 → 동시에 눌러도 하나만 성공, 나머지는 409.
 * 처리하면 이력(gym_reviews)을 남기고 신청자에게 푸시. 승인하면 신청자가 그 체육관의 관리자가 된다.
 */
@Service
@RequiredArgsConstructor
public class AdminGymService {

    private static final int MAX_RESULTS = 100;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final AdminGuard adminGuard;
    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final GymManagerRepository gymManagerRepository;
    private final GymReviewRepository gymReviewRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 상태별 목록 (대기는 오래된 신청부터, 처리된 건 최근 것부터), 최대 100개 */
    @Transactional(readOnly = true)
    public List<AdminGymResponse> list(Long adminId, GymApprovalStatus status) {
        adminGuard.requireAdmin(adminId);
        List<Gym> gyms = status == GymApprovalStatus.PENDING
                ? gymRepository.findByStatusOrderByCreatedAtAscIdAsc(status, Limit.of(MAX_RESULTS))
                : gymRepository.findByStatusOrderByCreatedAtDescIdDesc(status, Limit.of(MAX_RESULTS));
        if (gyms.isEmpty()) {
            return List.of();
        }
        List<Long> ids = gyms.stream().map(Gym::getId).toList();
        Map<Long, Long> courtCounts = courtRepository.countByGymIds(ids).stream()
                .collect(Collectors.toMap(GymCount::gymId, GymCount::count));
        // 체육관마다 마지막 처리 하나 (최근 순으로 받아서 처음 것만)
        Map<Long, GymReview> lastReviews = new LinkedHashMap<>();
        for (GymReview r : gymReviewRepository.findByGymIdInOrderByReviewedAtDescIdDesc(ids)) {
            lastReviews.putIfAbsent(r.getGymId(), r);
        }
        Set<Long> userIds = new HashSet<>();
        gyms.forEach(g -> userIds.add(g.getCreatedBy()));
        lastReviews.values().forEach(r -> userIds.add(r.getReviewerId()));
        Map<Long, User> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return gyms.stream().map(g -> {
            GymReview review = lastReviews.get(g.getId());
            return new AdminGymResponse(
                    g.getId(), g.getName(), g.getAddress(), g.getLatitude(), g.getLongitude(), g.getPhone(),
                    g.getOpenTime().format(HH_MM), g.getCloseTime().format(HH_MM), g.getAuthRadiusM(),
                    courtCounts.getOrDefault(g.getId(), 0L), g.getStatus(), g.getCreatedAt(),
                    new AdminGymResponse.Applicant(g.getCreatedBy(), nickname(users, g.getCreatedBy())),
                    review == null ? null : new AdminGymResponse.Review(
                            review.getResult(), review.getReason(), nickname(users, review.getReviewerId()),
                            review.getReviewedAt()));
        }).toList();
    }

    @Transactional
    public GymReviewResponse approve(Long adminId, Long gymId) {
        adminGuard.requireAdmin(adminId);
        Gym gym = changeFromPending(gymId, GymApprovalStatus.APPROVED);
        Instant now = clock.instant();
        gymReviewRepository.save(GymReview.approved(gymId, adminId, now));
        gymManagerRepository.save(GymManager.create(gym.getCreatedBy(), gymId));
        events.publishEvent(PushEvent.of(List.of(gym.getCreatedBy()), PushType.GYM_APPROVED,
                "'" + gym.getName() + "' 체육관이 승인됐어요. 이제 체크인할 수 있어요.", null));
        return new GymReviewResponse(gymId, GymApprovalStatus.APPROVED, null, now);
    }

    @Transactional
    public GymReviewResponse reject(Long adminId, Long gymId, String reason) {
        adminGuard.requireAdmin(adminId);
        String trimmed = reason.trim();
        Gym gym = changeFromPending(gymId, GymApprovalStatus.REJECTED);
        Instant now = clock.instant();
        gymReviewRepository.save(GymReview.rejected(gymId, adminId, trimmed, now));
        events.publishEvent(PushEvent.of(List.of(gym.getCreatedBy()), PushType.GYM_REJECTED,
                "'" + gym.getName() + "' 체육관 등록이 반려됐어요. 사유: " + trimmed, null));
        return new GymReviewResponse(gymId, GymApprovalStatus.REJECTED, trimmed, now);
    }

    /** PENDING → next (조건부 UPDATE). 없는 체육관이면 404, 이미 처리됐으면 409 */
    private Gym changeFromPending(Long gymId, GymApprovalStatus next) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GYM_NOT_FOUND));
        if (gymRepository.changeStatus(gymId, GymApprovalStatus.PENDING, next) == 0) {
            throw new BusinessException(ErrorCode.GYM_NOT_PENDING);
        }
        return gym;
    }

    private static String nickname(Map<Long, User> users, Long userId) {
        User user = users.get(userId);
        return user == null ? null : user.getDisplayNickname();
    }
}
