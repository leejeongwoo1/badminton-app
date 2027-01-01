package io.github.leejeongwoo1.badminton.game.dto;

import io.github.leejeongwoo1.badminton.game.GameStatus;

/** 승패 제출 후 게임 상태 (ENDED = 아직 모으는 중, CONFIRMED/VOIDED = 4명이 다 골라 바로 판정됨) */
public record ResultResponse(Long gameId, GameStatus status) {
}
