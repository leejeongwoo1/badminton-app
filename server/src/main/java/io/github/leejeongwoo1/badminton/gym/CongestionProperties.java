package io.github.leejeongwoo1.badminton.gym;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.properties의 gym.congestion.* 값 (혼잡도 기준, 코트 1면당 인원)
 * - quietBelow 미만이면 QUIET
 * - quietBelow 이상 busyAbove 이하면 NORMAL
 * - busyAbove 초과면 BUSY
 */
@ConfigurationProperties(prefix = "gym.congestion")
public record CongestionProperties(double quietBelow, double busyAbove) {

    public CongestionProperties {
        if (quietBelow <= 0 || busyAbove < quietBelow) {
            throw new IllegalStateException("gym.congestion은 0 < quiet-below <= busy-above 여야 합니다.");
        }
    }
}
