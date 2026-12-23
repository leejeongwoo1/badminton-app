package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.user.Gender;
import java.time.Instant;
import java.util.Set;

/** 매칭 대기자 1명 */
public record MatchCandidate(Long queueEntryId, Long checkInId, Long userId,
                             Gender gender, int mmr, Instant enqueuedAt, Set<GameMode> modes) {

    /** 이 사람이 이 모드로 매칭될 수 있는가 (골랐고, 성별도 맞음) */
    boolean canPlay(GameMode mode) {
        return modes.contains(mode) && mode.allows(gender);
    }
}
