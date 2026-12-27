package io.github.leejeongwoo1.badminton.admin.dto;

import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import java.time.Instant;

/** 승인·반려 결과 */
public record GymReviewResponse(Long gymId, GymApprovalStatus status, String reason, Instant reviewedAt) {
}
