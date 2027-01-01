package io.github.leejeongwoo1.badminton.game;

/** game_players.left_reason: 이 사람 때문에 팀이 해산된 이유 */
public enum LeaveReason {
    DECLINED,     // 확인 전 "이번엔 빠질게요"
    LEFT,         // 4명 확인 후(코트 대기 중) "팀에서 빠지기"
    TIMEOUT,      // 3분 안에 확인 안 함
    CHECKED_OUT   // 확인 단계·코트 대기 중 체크아웃 (자동 체크아웃 포함)
}
