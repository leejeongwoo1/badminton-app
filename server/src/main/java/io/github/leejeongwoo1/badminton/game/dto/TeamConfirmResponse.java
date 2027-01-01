package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameStatus;

/**
 * POST /games/{gameId}/confirm: 확인 후 게임 상태와 확인한 인원(0~4).
 * 4명이 다 확인하면 status는 WAITING_COURT(빈 코트가 있으면 바로 IN_PROGRESS)
 */
public record TeamConfirmResponse(Long gameId, GameStatus status, int confirmedCount) {
}
