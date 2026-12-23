package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.game.GameMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 매칭 알고리즘 (DB와 무관한 순수 계산이라 단위 테스트로 규칙을 검증한다).
 *
 * <ol>
 *   <li>가장 오래 기다린 사람(기준)을 반드시 넣는다</li>
 *   <li>나머지 3명은 기준과 MMR이 가장 가까운 사람 (같으면 먼저 온 사람)</li>
 *   <li>4명의 MMR 차이(최고 − 최저)는 기준의 대기 시간에 따라 허용: 처음 200, 2분마다 +100, 10분 이상이면 제한 없음</li>
 *   <li>기준으로 지금 만들 수 없으면 다음으로 오래 기다린 사람을 기준으로 시도</li>
 *   <li>기준이 고른 모드가 여러 개면 MMR 차이가 가장 작은 모드 (같으면 남복·여복·혼복·성별 무관 순)</li>
 *   <li>팀은 두 팀의 MMR 합 차이가 가장 작게 나눈다 (혼복은 팀마다 남녀 1명씩)</li>
 * </ol>
 */
public final class Matcher {

    static final int BASE_SPREAD = 200;
    static final int SPREAD_STEP = 100;
    static final Duration STEP_INTERVAL = Duration.ofMinutes(2);
    static final Duration UNLIMITED_AFTER = Duration.ofMinutes(10);

    private Matcher() {
    }

    /** 기다린 시간에 따른 허용 MMR 차이 */
    static int allowedSpread(Duration waited) {
        if (waited.compareTo(UNLIMITED_AFTER) >= 0) {
            return Integer.MAX_VALUE;
        }
        long steps = Math.max(0, waited.toMillis() / STEP_INTERVAL.toMillis());
        return BASE_SPREAD + (int) steps * SPREAD_STEP;
    }

    /** 대기자 중 지금 만들 수 있는 게임 1개 (없으면 empty) */
    public static Optional<Match> findMatch(List<MatchCandidate> candidates, Instant now) {
        List<MatchCandidate> byWaiting = candidates.stream()
                .sorted(Comparator.comparing(MatchCandidate::enqueuedAt).thenComparing(MatchCandidate::queueEntryId))
                .toList();

        for (MatchCandidate anchor : byWaiting) {
            int allowed = allowedSpread(Duration.between(anchor.enqueuedAt(), now));
            Optional<Match> match = bestForAnchor(anchor, byWaiting, allowed);
            if (match.isPresent()) {
                return match;
            }
        }
        return Optional.empty();
    }

    private static Optional<Match> bestForAnchor(MatchCandidate anchor, List<MatchCandidate> all, int allowed) {
        List<MatchCandidate> best = null;
        GameMode bestMode = null;
        for (GameMode mode : GameMode.values()) {          // 선언 순서 = 동점일 때 우선순위
            if (!anchor.canPlay(mode)) {
                continue;
            }
            List<MatchCandidate> group = pickGroup(anchor, all, mode);
            if (group == null || spread(group) > allowed) {
                continue;
            }
            if (best == null || spread(group) < spread(best)) {
                best = group;
                bestMode = mode;
            }
        }
        return best == null ? Optional.empty() : Optional.of(splitTeams(bestMode, best));
    }

    /** 기준 + 이 모드로 함께 칠 수 있는 사람 중 MMR이 가장 가까운 3명 (성별 구성 포함) */
    private static List<MatchCandidate> pickGroup(MatchCandidate anchor, List<MatchCandidate> all, GameMode mode) {
        Comparator<MatchCandidate> closest = Comparator
                .comparingInt((MatchCandidate c) -> Math.abs(c.mmr() - anchor.mmr()))
                .thenComparing(MatchCandidate::enqueuedAt)
                .thenComparing(MatchCandidate::queueEntryId);
        List<MatchCandidate> pool = all.stream()
                .filter(c -> !c.queueEntryId().equals(anchor.queueEntryId()) && c.canPlay(mode))
                .sorted(closest)
                .toList();

        List<MatchCandidate> group = new ArrayList<>(4);
        group.add(anchor);
        if (mode == GameMode.MIXED_DOUBLES) {
            // 남녀 2명씩: 기준과 같은 성별 1명 + 다른 성별 2명
            List<MatchCandidate> same = pool.stream().filter(c -> c.gender() == anchor.gender()).limit(1).toList();
            List<MatchCandidate> other = pool.stream().filter(c -> c.gender() != anchor.gender()).limit(2).toList();
            if (same.size() < 1 || other.size() < 2) {
                return null;
            }
            group.addAll(same);
            group.addAll(other);
        } else {
            // 남복·여복은 canPlay에서 이미 성별이 걸러짐, 성별 무관은 제한 없음
            if (pool.size() < 3) {
                return null;
            }
            group.addAll(pool.subList(0, 3));
        }
        return group;
    }

    static int spread(List<MatchCandidate> group) {
        int max = group.stream().mapToInt(MatchCandidate::mmr).max().orElseThrow();
        int min = group.stream().mapToInt(MatchCandidate::mmr).min().orElseThrow();
        return max - min;
    }

    /** 4명을 2:2로 나누는 3가지 방법 중 MMR 합 차이가 가장 작은 것 */
    static Match splitTeams(GameMode mode, List<MatchCandidate> p) {
        int[][] splits = {{0, 1, 2, 3}, {0, 2, 1, 3}, {0, 3, 1, 2}};
        Match best = null;
        int bestDiff = Integer.MAX_VALUE;
        for (int[] s : splits) {
            List<MatchCandidate> a = List.of(p.get(s[0]), p.get(s[1]));
            List<MatchCandidate> b = List.of(p.get(s[2]), p.get(s[3]));
            if (mode == GameMode.MIXED_DOUBLES && (!isMixedPair(a) || !isMixedPair(b))) {
                continue;
            }
            int diff = Math.abs(sum(a) - sum(b));
            if (diff < bestDiff) {
                bestDiff = diff;
                best = new Match(mode, a, b);
            }
        }
        return best;
    }

    private static boolean isMixedPair(List<MatchCandidate> team) {
        return team.get(0).gender() != team.get(1).gender();
    }

    private static int sum(List<MatchCandidate> team) {
        return team.get(0).mmr() + team.get(1).mmr();
    }
}
