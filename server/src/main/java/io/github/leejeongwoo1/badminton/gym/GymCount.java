package io.github.leejeongwoo1.badminton.gym;

/** 체육관별 개수 (코트 수, 체크인 인원 등을 한 번에 모아 셀 때 쓰는 조회 결과) */
public record GymCount(Long gymId, Long count) {
}
