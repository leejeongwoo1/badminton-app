package io.github.leejeongwoo1.badminton.dev;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.user.Gender;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 봇마다 고른 모드·점수 방식을 기억한다. 개발용이라 DB가 아니라 메모리에 둔다.
 * 서버를 다시 켜서 잊어버린 봇은 기본값(성별에 맞는 모드 전부, AGREE)으로 움직인다.
 */
@Profile("local")
@Component
class BotRegistry {

    record Settings(Set<GameMode> modes, BotResultMode resultMode) {
    }

    private final Map<Long, Settings> settings = new ConcurrentHashMap<>();

    void put(Long userId, Settings value) {
        settings.put(userId, value);
    }

    Settings get(Long userId, Gender gender) {
        return settings.getOrDefault(userId, new Settings(modesFor(gender), BotResultMode.AGREE));
    }

    static Set<GameMode> modesFor(Gender gender) {
        return Arrays.stream(GameMode.values())
                .filter(mode -> mode.allows(gender))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(GameMode.class)));
    }
}
