package io.github.leejeongwoo1.badminton.game.dto;

import jakarta.validation.constraints.NotNull;

/** 점수 제출·수정. 21점제 규칙은 서비스에서 INVALID_SCORE로 검사 */
public record ScoreRequest(@NotNull Integer teamAScore, @NotNull Integer teamBScore) {
}
