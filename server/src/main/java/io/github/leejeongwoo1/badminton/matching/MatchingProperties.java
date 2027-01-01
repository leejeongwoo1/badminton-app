package io.github.leejeongwoo1.badminton.matching;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.properties의 matching.* 값
 * - confirmTimeout: 팀이 정해진 뒤 4명이 모두 "확인했어요"를 눌러야 하는 시간 (지나면 팀 해산)
 */
@ConfigurationProperties(prefix = "matching")
public record MatchingProperties(Duration confirmTimeout) {

    public MatchingProperties {
        if (confirmTimeout == null || confirmTimeout.isNegative() || confirmTimeout.isZero()) {
            throw new IllegalStateException("matching.confirm-timeout은 0보다 커야 합니다.");
        }
    }
}
