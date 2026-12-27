package io.github.leejeongwoo1.badminton.gym;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 체육관 승인·반려 이력 (V7 gym_reviews): 누가, 언제, 결과, 사유. 한 번 쓰면 바꾸지 않는다 */
@Entity
@Table(name = "gym_reviews")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GymReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long gymId;

    @Column(nullable = false, updatable = false)
    private Long reviewerId;

    /** APPROVED 또는 REJECTED */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private GymApprovalStatus result;

    /** 반려 사유 (반려는 필수, 승인은 null) */
    @Column(updatable = false)
    private String reason;

    @Column(nullable = false, updatable = false)
    private Instant reviewedAt;

    public static GymReview approved(Long gymId, Long reviewerId, Instant at) {
        return of(gymId, reviewerId, GymApprovalStatus.APPROVED, null, at);
    }

    public static GymReview rejected(Long gymId, Long reviewerId, String reason, Instant at) {
        return of(gymId, reviewerId, GymApprovalStatus.REJECTED, reason, at);
    }

    private static GymReview of(Long gymId, Long reviewerId, GymApprovalStatus result, String reason, Instant at) {
        GymReview review = new GymReview();
        review.gymId = gymId;
        review.reviewerId = reviewerId;
        review.result = result;
        review.reason = reason;
        review.reviewedAt = at;
        return review;
    }
}
