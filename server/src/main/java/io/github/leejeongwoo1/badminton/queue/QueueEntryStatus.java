package io.github.leejeongwoo1.badminton.queue;

public enum QueueEntryStatus {
    WAITING,    // 매칭 대기 중
    MATCHED,    // 매칭됨 (game_id가 채워짐)
    CANCELLED   // 취소 (매칭 취소, 체크아웃)
}
