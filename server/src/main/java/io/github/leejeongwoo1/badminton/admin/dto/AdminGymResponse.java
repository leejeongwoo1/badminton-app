package io.github.leejeongwoo1.badminton.admin.dto;

import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 관리자 체육관 목록의 한 줄 (승인 화면은 이것만으로 상세까지 그린다).
 * applicant = 신청자, lastReview = 마지막 승인·반려 (대기 중이면 null)
 */
public record AdminGymResponse(
        Long gymId,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        String phone,
        String openTime,
        String closeTime,
        int authRadiusM,
        long courtCount,
        GymApprovalStatus status,
        Instant createdAt,
        Applicant applicant,
        Review lastReview
) {

    public record Applicant(Long userId, String nickname) {
    }

    public record Review(GymApprovalStatus result, String reason, String reviewerNickname, Instant reviewedAt) {
    }
}
