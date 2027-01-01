package io.github.leejeongwoo1.badminton.dev.dto;

import io.github.leejeongwoo1.badminton.dev.BotResultMode;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.util.Set;

public record BotResponse(Long userId, String nickname, Gender gender, Grade grade, int mmr,
                          Set<GameMode> modes, BotResultMode resultMode) {
}
