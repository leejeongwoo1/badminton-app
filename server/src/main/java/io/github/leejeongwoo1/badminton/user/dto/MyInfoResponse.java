package io.github.leejeongwoo1.badminton.user.dto;

import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;

/** GET /users/me. gamesPlayed = 결과가 확정된 게임 수 */
public record MyInfoResponse(Long userId, String nickname, Gender gender, Grade grade, int mmr, long gamesPlayed) {
}
