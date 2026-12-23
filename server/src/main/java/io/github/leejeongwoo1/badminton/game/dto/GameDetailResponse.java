package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import java.time.Instant;
import java.util.List;

/**
 * GET /games/{gameId}: GameSummary + 결과 정보 + 점수 제출 현황(모두 공개).
 * teamAScore·teamBScore는 확정됐을 때만, resultDeadline은 점수 입력 대기·불일치 중에만 값이 있다.
 */
public record GameDetailResponse(
        Long gameId, GameMode mode, GameStatus status, Integer courtNumber,
        Instant startedAt, Instant endedAt, Instant resultDeadline,
        Integer teamAScore, Integer teamBScore,
        List<Player> teamA, List<Player> teamB,
        List<Submission> submissions
) {

    /** mmrBefore·mmrAfter는 확정됐을 때만 */
    public record Player(Long userId, String nickname, boolean noShow, Integer mmrBefore, Integer mmrAfter) {
    }

    public record Submission(Long userId, int teamAScore, int teamBScore, Instant updatedAt) {
    }
}
