package io.github.leejeongwoo1.badminton.checkin.dto;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.gym.Gym;
import java.time.Instant;

public record CheckInResponse(
        Long checkInId,
        Long gymId,
        String gymName,
        CheckInStatus status,
        Instant checkedInAt
) {

    public static CheckInResponse of(CheckIn checkIn, Gym gym) {
        return new CheckInResponse(checkIn.getId(), gym.getId(), gym.getName(),
                checkIn.getStatus(), checkIn.getCheckedInAt());
    }
}
