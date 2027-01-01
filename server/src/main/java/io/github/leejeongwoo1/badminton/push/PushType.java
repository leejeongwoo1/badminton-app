package io.github.leejeongwoo1.badminton.push;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 푸시 종류 (API 명세 7장). title은 알림 제목, 본문은 상황마다 PushEvent에서 정한다 */
@Getter
@RequiredArgsConstructor
public enum PushType {
    TEAM_FORMED("팀 확정"),
    MATCHED_WAITING_COURT("코트 대기"),
    MATCH_CANCELLED("매칭 취소"),
    COURT_ASSIGNED("게임 시작"),
    GAME_CANCELLED("다시 매칭 중"),
    GAME_ENDED("게임 끝"),
    RESULT_CONFIRMED("결과 확정"),
    AUTO_CHECKED_OUT("체크아웃"),
    GYM_APPLIED("체육관 등록 신청"),
    GYM_APPROVED("체육관 승인"),
    GYM_REJECTED("체육관 반려");

    private final String title;
}
