package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameResult;
import jakarta.validation.constraints.NotNull;

/** POST /games/{gameId}/result: 우리 팀 결과 (WIN = 이겼어요, LOSS = 졌어요) */
public record ResultRequest(@NotNull GameResult result) {
}
