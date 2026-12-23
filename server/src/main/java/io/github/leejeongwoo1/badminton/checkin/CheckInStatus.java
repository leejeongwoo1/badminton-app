package io.github.leejeongwoo1.badminton.checkin;

/** 사용자 상태 (상태 다이어그램 '사용자 상태' 페이지와 1:1) */
public enum CheckInStatus {
    RESTING,          // 휴식
    QUEUED,           // 매칭 대기
    MATCHED,          // 매칭됨 (코트 대기)
    PLAYING,          // 게임 중
    AWAITING_RESULT,  // 결과 입력 중
    CHECKED_OUT       // 체크아웃
}
