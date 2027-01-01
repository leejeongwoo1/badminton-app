package io.github.leejeongwoo1.badminton.dev.dto;

import io.github.leejeongwoo1.badminton.dev.BotResultMode;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 봇 만들기. count 말고는 모두 생략 가능:
 * gender·grade는 봇마다 무작위, modes는 성별에 맞는 모드 전부, resultMode는 AGREE.
 */
public record BotCreateRequest(
        @NotNull @Min(1) @Max(20) Integer count,
        Gender gender,
        Grade grade,
        List<GameMode> modes,
        BotResultMode resultMode) {
}
