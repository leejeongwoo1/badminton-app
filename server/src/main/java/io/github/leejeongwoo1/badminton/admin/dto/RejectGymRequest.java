package io.github.leejeongwoo1.badminton.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 반려 사유 (신청자에게 그대로 보인다) */
public record RejectGymRequest(@NotBlank @Size(max = 500) String reason) {
}
