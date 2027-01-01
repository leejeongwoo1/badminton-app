package io.github.leejeongwoo1.badminton.game;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.properties의 game.result.* 값
 * - collectWindow: 게임 끝(처음 고른 승패) 후 이 시간이 지나면 4명이 다 안 골랐어도 집계를 마감한다
 * - abandonAfter: 승패 없이 시작 후 이 시간이 지나면 방치된 게임으로 무효
 */
@ConfigurationProperties(prefix = "game.result")
public record GameResultProperties(Duration collectWindow, Duration abandonAfter) {

    public GameResultProperties {
        if (collectWindow == null || collectWindow.isNegative() || collectWindow.isZero()
                || abandonAfter == null || abandonAfter.isNegative() || abandonAfter.isZero()) {
            throw new IllegalStateException("game.result.collect-window·abandon-after는 0보다 커야 합니다.");
        }
    }
}
