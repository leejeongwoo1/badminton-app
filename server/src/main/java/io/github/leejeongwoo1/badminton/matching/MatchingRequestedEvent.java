package io.github.leejeongwoo1.badminton.matching;

/** "이 체육관 매칭을 다시 시도해 달라" (대기열 진입, 게임 해체 후 발행) */
public record MatchingRequestedEvent(Long gymId) {
}
