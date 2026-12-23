package io.github.leejeongwoo1.badminton.gym.dto;

import io.github.leejeongwoo1.badminton.gym.Court;
import io.github.leejeongwoo1.badminton.gym.CourtStatus;
import io.github.leejeongwoo1.badminton.gym.Gym;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

public record GymDetailResponse(
        Long gymId,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        int authRadiusM,
        LocalTime openTime,
        LocalTime closeTime,
        List<CourtResponse> courts
) {

    /** 코트 하나의 정보 */
    public record CourtResponse(int courtNumber, CourtStatus status) {
    }

    public static GymDetailResponse from(Gym gym, List<Court> courts) {
        List<CourtResponse> courtResponses = courts.stream()
                .map(court -> new CourtResponse(court.getCourtNumber(), court.getStatus()))
                .toList();

        return new GymDetailResponse(
                gym.getId(), gym.getName(), gym.getAddress(),
                gym.getLatitude(), gym.getLongitude(), gym.getAuthRadiusM(),
                gym.getOpenTime(), gym.getCloseTime(),
                courtResponses
        );
    }
}