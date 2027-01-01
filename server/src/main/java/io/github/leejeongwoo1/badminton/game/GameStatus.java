package io.github.leejeongwoo1.badminton.game;

/** 게임 상태 (상태 다이어그램 '게임 상태' 페이지와 1:1) */
public enum GameStatus {
    WAITING_COURT,      // 빈 코트 대기
    IN_PROGRESS,        // 진행 중
    ENDED,              // 게임 끝, 승패 모으는 중 (4명 다 고르거나 게임 끝 후 game.result.collect-window)
    CONFIRMED,          // 확정 (제출한 승패가 모두 같음 → MMR 반영)
    VOIDED,             // 무효 (승패가 다르거나 0건, 또는 방치) → MMR 반영 안 함
    CANCELLED           // 폐기/해체
}
