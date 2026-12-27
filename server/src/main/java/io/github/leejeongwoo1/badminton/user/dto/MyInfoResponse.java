package io.github.leejeongwoo1.badminton.user.dto;

import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.Role;

/** GET /users/me. gamesPlayed = 결과가 확정된 게임 수, role = USER/ADMIN (앱이 관리자 메뉴를 보일지 정함) */
public record MyInfoResponse(Long userId, String nickname, Gender gender, Grade grade, int mmr, long gamesPlayed,
                             Role role) {
}
