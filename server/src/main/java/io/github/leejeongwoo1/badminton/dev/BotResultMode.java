package io.github.leejeongwoo1.badminton.dev;

/** 봇이 승패를 고르는 방식 */
public enum BotResultMode {
    /** 이미 누가 골랐으면 그 결과와 맞게(같은 팀이 이겼다고), 아무도 안 골랐으면 무작위 (기본) */
    AGREE,
    /** 봇마다 무작위 → 승패 불일치(무효) 흐름 테스트용 */
    RANDOM,
    /** 고르지 않음 → 집계 마감(무효) 흐름 테스트용 */
    NONE
}
