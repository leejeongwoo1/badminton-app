package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import java.time.Instant;
import java.util.List;

/** GET /me/current의 game. courtNumber·startedAt은 코트 대기 중이면 null */
public record GameSummary(Long gameId, GameMode mode, GameStatus status, Integer courtNumber, Instant startedAt,
                          List<GamePlayerView> teamA, List<GamePlayerView> teamB) {
}
