package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.Instant;
import java.util.List;

/**
 * GET /me/current의 game. courtNumber·startedAt은 코트 배정 전이면 null,
 * confirmDeadline은 팀 확인 중(CONFIRMING)에만 (이때까지 4명이 다 확인하지 않으면 해산).
 */
public record GameSummary(Long gameId, GameMode mode, GameStatus status, Integer courtNumber, Instant startedAt,
                          Instant confirmDeadline, List<Player> teamA, List<Player> teamB) {

    /**
     * 4명이 모두 확인하기 전에는 나 말고 3명의 userId·nickname·grade를 숨긴다(null, 닷지 방지).
     * 팀 위치(우리 팀/상대 팀)와 확인 여부(teamConfirmed)는 보인다.
     */
    public record Player(Long userId, String nickname, Grade grade, boolean teamConfirmed) {
    }
}
