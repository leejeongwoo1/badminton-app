package io.github.leejeongwoo1.badminton.gym.dto;

import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import java.time.Instant;

/** 내가 신청한 체육관 하나: 상태와 (반려면) 사유. reviewedAt은 아직 처리 안 됐으면 null */
public record MyGymResponse(Long gymId, String name, String address, GymApprovalStatus status,
                            Instant createdAt, String rejectReason, Instant reviewedAt) {
}
