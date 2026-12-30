package io.github.leejeongwoo1.badminton.gym.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.leejeongwoo1.badminton.gym.Congestion;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.math.BigDecimal;

/**
 * 체육관 목록의 한 줄 (주변 목록·이름 검색 공통).
 * distanceM·distanceKm은 내 위치를 보내지 않은 검색이면 null.
 * mainGrade는 체크인한 사람이 없으면, mainAgeGroup은 출생연도를 아는 체크인 인원이 10명 미만이면 null.
 * closingInMinutes는 종료까지 60분 이내일 때만 (아니면 null).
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
        long checkedInCount,
        BigDecimal distanceKm,
        Congestion congestion,
        Grade mainGrade,
        String mainAgeGroup,
        Integer closingInMinutes
) {
}
