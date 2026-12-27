package io.github.leejeongwoo1.badminton.gym.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalTime;

public record GymCreateRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 255) String address,
        @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
        @Min(10) @Max(1000) int authRadiusM,
        @NotNull LocalTime openTime,
        @NotNull LocalTime closeTime,
        @Min(1) @Max(30) int courtCount,
        // 대표번호: 02-123-4567, 031-1234-5678, 010-1234-5678, 1588-1234 (하이픈 생략 가능)
        @NotBlank @Pattern(regexp = PHONE_PATTERN) String phone
) {
    public static final String PHONE_PATTERN = "^\\s*(0\\d{1,2}-?\\d{3,4}-?\\d{4}|1\\d{3}-?\\d{4})\\s*$";

}