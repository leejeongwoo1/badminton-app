package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.user.Grade;

/** 지금 체크인한 사람의 급수·출생연도 (체육관 카드의 주 급수·주 연령대 계산용 조회 결과). birthYear는 기존 회원이면 null */
public record GymMemberProfile(Long gymId, Grade grade, Integer birthYear) {
}
