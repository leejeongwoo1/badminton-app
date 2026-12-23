package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.game.GameMode;
import java.util.List;
import java.util.stream.Stream;

/** 매칭 결과: 모드 + 팀 A 2명 + 팀 B 2명 */
public record Match(GameMode mode, List<MatchCandidate> teamA, List<MatchCandidate> teamB) {

    public List<MatchCandidate> players() {
        return Stream.concat(teamA.stream(), teamB.stream()).toList();
    }
}
