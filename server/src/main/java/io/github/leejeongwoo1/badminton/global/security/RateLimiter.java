package io.github.leejeongwoo1.badminton.global.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 키(IP·이메일 등)별 요청 횟수 제한. 고정 창 방식: 창이 시작되고 window 동안 limit번까지만 허용.
 * 서버가 1대라 메모리에만 둔다 (재시작하면 초기화). 서버를 여러 대로 늘리면 Redis 등으로 옮길 것.
 */
@Component
@RequiredArgsConstructor
public class RateLimiter {

    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    /** 한 번 쓰고 허용되면 true, 이미 limit번을 다 썼으면 false (횟수를 더 올리지 않음) */
    public boolean tryAcquire(String key, int limit, Duration window) {
        Instant now = clock.instant();
        boolean[] allowed = new boolean[1];
        windows.compute(key, (k, w) -> {
            Window current = (w == null || w.isExpired(now)) ? new Window(now.plus(window), 0) : w;
            allowed[0] = current.count < limit;
            return allowed[0] ? new Window(current.expiresAt, current.count + 1) : current;
        });
        return allowed[0];
    }

    /** 이미 limit번을 다 썼는지 (횟수는 안 올림) */
    public boolean isExhausted(String key, int limit) {
        Window w = windows.get(key);
        return w != null && !w.isExpired(clock.instant()) && w.count >= limit;
    }

    /** 만료된 기록을 지워 메모리가 계속 늘지 않게 */
    @Scheduled(fixedDelay = 600_000)
    public void removeExpired() {
        Instant now = clock.instant();
        windows.values().removeIf(w -> w.isExpired(now));
    }

    private record Window(Instant expiresAt, int count) {
        boolean isExpired(Instant now) {
            return !now.isBefore(expiresAt);
        }
    }
}
