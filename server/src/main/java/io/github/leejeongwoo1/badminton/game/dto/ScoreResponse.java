package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameStatus;
import java.time.Instant;

/**
 * resultDeadline: 결과가 정해지는 시각
 * (COLLECTING_SCORES = 첫 제출 + 10분, DISPUTED = 첫 제출 + 20분, 이미 끝났으면 null)
 */
public record ScoreResponse(Long submissionId, GameStatus gameStatus, Instant resultDeadline) {
}
