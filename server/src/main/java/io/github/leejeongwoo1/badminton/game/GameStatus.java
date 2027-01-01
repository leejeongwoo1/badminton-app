package io.github.leejeongwoo1.badminton.game;

/** games.status (상태 다이어그램의 게임 상태) */
public enum GameStatus {
    CONFIRMING,     // 팀 확정, 4명 확인 기다리는 중 (3분)
    WAITING_COURT,  // 4명 확인 끝, 코트 대기 줄
    IN_PROGRESS,    // 코트 배정 = 게임 중
    ENDED,          // 게임 끝, 승패 모으는 중
    CONFIRMED,      // 결과 확정 (MMR 반영)
    VOIDED,         // 무효 (승패 불일치·0건, 방치)
    CANCELLED       // 해산(확인 단계·코트 대기 중 이탈) 또는 불참 신고로 폐기
}
