package io.github.leejeongwoo1.badminton.gym.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/**
 * 체육관 목록의 한 줄 (주변 목록·이름 검색 공통).
 * distanceM은 내 위치를 보내지 않은 검색이면 null.
 */
public record GymSummaryResponse(
        Long gymId,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer distanceM,
        String openTime,
        String closeTime,
        @JsonProperty("isOpenNow") boolean isOpenNow,
        long courtCount,
        long checkedInCount
) {
}
