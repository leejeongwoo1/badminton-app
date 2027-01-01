package io.github.leejeongwoo1.badminton.gym.dto;

import io.github.leejeongwoo1.badminton.game.GameMode;

import io.github.leejeongwoo1.badminton.game.dto.GamePlayerView;
import io.github.leejeongwoo1.badminton.gym.CourtStatus;
import java.time.Instant;
import java.util.List;

/**
 * 체육관 현황.
 * waitingCount = 매칭 대기열에서 기다리는 사람 수, waitingGames = 코트 대기 줄의 팀 수(= waitingTeams 크기).
 * waitingTeams = 코트 대기 줄 (4명 확인이 끝난 순서, 맨 앞이 다음에 빈 코트로). 팀 확인 중인 게임은 없다.
 */
public record GymStatusResponse(
        Long gymId,
        long checkedInCount,
        long waitingCount,
        List<CourtItem> courts,
        long waitingGames,
        List<WaitingTeam> waitingTeams
) {

    /** teamA·teamB는 보는 사람이 이 체육관에 체크인했을 때만 (아니면 null) */
    public record WaitingTeam(Long gameId, GameMode mode, List<GamePlayerView> teamA, List<GamePlayerView> teamB) {
    }

    /**
     * startedAt은 게임 중인 코트만 (AVAILABLE이면 null).
     * teamA·teamB는 게임 중인 코트 + 보는 사람이 이 체육관에 체크인했을 때만 (아니면 null)
     */
    public record CourtItem(int courtNumber, CourtStatus status, Instant startedAt,
                            List<GamePlayerView> teamA, List<GamePlayerView> teamB) {
    }
}
