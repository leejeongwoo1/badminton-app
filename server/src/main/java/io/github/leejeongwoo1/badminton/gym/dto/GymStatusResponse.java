package io.github.leejeongwoo1.badminton.gym.dto;

import io.github.leejeongwoo1.badminton.gym.CourtStatus;
import java.time.Instant;
import java.util.List;

/**
 * 체육관 현황.
 * waitingCount = 매칭 대기열에서 기다리는 사람 수, waitingGames = 매칭됐지만 빈 코트를 기다리는 게임 수.
 */
public record GymStatusResponse(
        Long gymId,
        long checkedInCount,
        long waitingCount,
        List<CourtItem> courts,
        long waitingGames
) {

    /** startedAt은 게임 중인 코트만 (AVAILABLE이면 null) */
    public record CourtItem(int courtNumber, CourtStatus status, Instant startedAt) {
    }
}
