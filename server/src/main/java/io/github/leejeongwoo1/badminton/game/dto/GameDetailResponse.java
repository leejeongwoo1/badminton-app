package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameResult;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.Team;
import java.time.Instant;
import java.util.List;

/**
 * GET /games/{gameId}: GameSummary + 결과 정보. 점수는 없고 승패만.
 * winnerTeam은 확정(CONFIRMED)됐을 때만, resultDeadline은 승패를 모으는 중(ENDED)에만 값이 있다.
 */
public record GameDetailResponse(
        Long gameId, GameMode mode, GameStatus status, Integer courtNumber,
        Instant startedAt, Instant endedAt, Instant resultDeadline,
        Team winnerTeam,
        List<Player> teamA, List<Player> teamB
) {

    /**
     * result = 이 사람이 고른 우리 팀 결과(안 골랐으면 null, 참가자끼리 공개).
     * mmrBefore·mmrAfter는 확정됐을 때만.
     */
    public record Player(Long userId, String nickname, boolean noShow, GameResult result,
                         Integer mmrBefore, Integer mmrAfter) {
    }
}
