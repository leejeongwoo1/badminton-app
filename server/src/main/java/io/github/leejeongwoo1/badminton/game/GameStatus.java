package io.github.leejeongwoo1.badminton.game;

/** 게임 상태 (상태 다이어그램 '게임 상태' 페이지와 1:1) */
public enum GameStatus {
    WAITING_COURT,      // 빈 코트 대기
    IN_PROGRESS,        // 진행 중
    COLLECTING_SCORES,  // 점수 입력 대기 (첫 제출 후 10분)
    DISPUTED,           // 불일치 수정 대기
    CONFIRMED,          // 확정 (MMR 반영)
    VOIDED,             // 무효
    CANCELLED           // 폐기/해체
}
