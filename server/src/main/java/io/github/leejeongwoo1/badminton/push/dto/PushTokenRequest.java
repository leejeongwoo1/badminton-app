package io.github.leejeongwoo1.badminton.push.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PushTokenRequest(@NotBlank @Size(max = 512) String fcmToken) {
}
