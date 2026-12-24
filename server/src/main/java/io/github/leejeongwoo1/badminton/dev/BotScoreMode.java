package io.github.leejeongwoo1.badminton.dev;

/** 봇이 점수를 내는 방식 */
public enum BotScoreMode {
    /** 이미 누가 냈으면 그 점수를 그대로, 아무도 안 냈으면 무작위 유효 점수 (기본) */
    AGREE,
    /** 봇마다 무작위 점수 → 불일치(DISPUTED) 흐름 테스트용 */
    RANDOM,
    /** 내지 않음 → 10분 뒤 휴식·무효 흐름 테스트용 */
    NONE
}
