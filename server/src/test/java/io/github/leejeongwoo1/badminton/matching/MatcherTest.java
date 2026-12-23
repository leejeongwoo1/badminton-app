package io.github.leejeongwoo1.badminton.matching;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static io.github.leejeongwoo1.badminton.game.GameMode.MEN_DOUBLES;
import static io.github.leejeongwoo1.badminton.game.GameMode.MIXED_DOUBLES;
import static io.github.leejeongwoo1.badminton.user.Gender.FEMALE;
import static io.github.leejeongwoo1.badminton.user.Gender.MALE;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.user.Gender;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 매칭 규칙 단위 테스트 (DB 없음) */
class MatcherTest {

    static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    long nextId = 1;

    /** waitedSeconds 초 전부터 기다린 대기자 */
    MatchCandidate c(Gender gender, int mmr, long waitedSeconds, GameMode... modes) {
        long id = nextId++;
        return new MatchCandidate(id, id, id, gender, mmr, NOW.minusSeconds(waitedSeconds), EnumSet.of(modes[0], modes));
    }

    static List<Integer> mmrs(List<MatchCandidate> team) {
        return team.stream().map(MatchCandidate::mmr).sorted().toList();
    }

    @Test
    void 허용_MMR_차이는_처음_200_2분마다_100씩_10분부터_제한_없음() {
        assertThat(Matcher.allowedSpread(Duration.ZERO)).isEqualTo(200);
        assertThat(Matcher.allowedSpread(Duration.ofSeconds(119))).isEqualTo(200);
        assertThat(Matcher.allowedSpread(Duration.ofMinutes(2))).isEqualTo(300);
        assertThat(Matcher.allowedSpread(Duration.ofSeconds(599))).isEqualTo(600);
        assertThat(Matcher.allowedSpread(Duration.ofMinutes(10))).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void 조건이_맞는_4명이면_매칭되고_팀_MMR_합_차이가_가장_작게_나눈다() {
        List<MatchCandidate> all = List.of(
                c(MALE, 1000, 40, ANY), c(MALE, 1100, 30, ANY), c(MALE, 1150, 20, ANY), c(MALE, 1200, 10, ANY));

        Match match = Matcher.findMatch(all, NOW).orElseThrow();

        assertThat(match.mode()).isEqualTo(ANY);
        // {1000,1200}=2200 vs {1100,1150}=2250 → 차이 50이 최소
        assertThat(List.of(mmrs(match.teamA()), mmrs(match.teamB())))
                .containsExactlyInAnyOrder(List.of(1000, 1200), List.of(1100, 1150));
    }

    @Test
    void MMR_차이가_허용_범위를_넘으면_기다려야_매칭된다() {
        // 차이 300: 방금 들어왔으면(허용 200) 안 되고, 기준이 2분 기다렸으면(허용 300) 된다
        assertThat(Matcher.findMatch(List.of(
                c(MALE, 1000, 60, ANY), c(MALE, 1100, 50, ANY), c(MALE, 1200, 40, ANY), c(MALE, 1300, 30, ANY)), NOW))
                .isEmpty();
        assertThat(Matcher.findMatch(List.of(
                c(MALE, 1000, 120, ANY), c(MALE, 1100, 50, ANY), c(MALE, 1200, 40, ANY), c(MALE, 1300, 30, ANY)), NOW))
                .isPresent();
    }

    @Test
    void 기준이_10분_넘게_기다리면_MMR_차이와_상관없이_매칭된다() {
        List<MatchCandidate> all = List.of(
                c(MALE, 800, 600, ANY), c(MALE, 1000, 50, ANY), c(MALE, 1600, 40, ANY), c(MALE, 1600, 30, ANY));

        assertThat(Matcher.findMatch(all, NOW)).isPresent();
    }

    @Test
    void 가장_오래_기다린_사람을_넣고_나머지는_그_사람과_MMR이_가까운_순서() {
        MatchCandidate anchor = c(MALE, 1200, 100, ANY);
        MatchCandidate far = c(MALE, 1000, 90, ANY);        // 두 번째로 오래 기다렸지만 MMR이 멀다
        MatchCandidate a = c(MALE, 1190, 30, ANY);
        MatchCandidate b = c(MALE, 1210, 20, ANY);
        MatchCandidate d = c(MALE, 1230, 10, ANY);

        Match match = Matcher.findMatch(List.of(anchor, far, a, b, d), NOW).orElseThrow();

        assertThat(match.players()).containsExactlyInAnyOrder(anchor, a, b, d);
    }

    @Test
    void MMR이_같으면_먼저_온_사람이_뽑힌다() {
        MatchCandidate anchor = c(MALE, 1200, 100, ANY);
        MatchCandidate early = c(MALE, 1200, 50, ANY);
        MatchCandidate mid = c(MALE, 1200, 40, ANY);
        MatchCandidate late1 = c(MALE, 1200, 30, ANY);
        MatchCandidate late2 = c(MALE, 1200, 20, ANY);

        Match match = Matcher.findMatch(List.of(late2, late1, mid, early, anchor), NOW).orElseThrow();

        assertThat(match.players()).containsExactlyInAnyOrder(anchor, early, mid, late1);
    }

    @Test
    void 가장_오래_기다린_사람으로_못_만들면_다음_사람을_기준으로_시도한다() {
        MatchCandidate stuck = c(MALE, 1200, 100, MEN_DOUBLES);   // 남복을 원하는 사람이 혼자
        List<MatchCandidate> others = List.of(
                c(FEMALE, 1200, 50, ANY), c(MALE, 1200, 40, ANY), c(FEMALE, 1200, 30, ANY), c(MALE, 1200, 20, ANY));

        Match match = Matcher.findMatch(concat(stuck, others), NOW).orElseThrow();

        assertThat(match.players()).containsExactlyInAnyOrderElementsOf(others);
    }

    @Test
    void 혼복은_팀마다_남녀_1명씩() {
        List<MatchCandidate> all = List.of(
                c(MALE, 1000, 40, MIXED_DOUBLES), c(MALE, 1180, 30, MIXED_DOUBLES),
                c(FEMALE, 1020, 20, MIXED_DOUBLES), c(FEMALE, 1200, 10, MIXED_DOUBLES));

        Match match = Matcher.findMatch(all, NOW).orElseThrow();

        assertThat(match.mode()).isEqualTo(MIXED_DOUBLES);
        assertThat(match.teamA()).extracting(MatchCandidate::gender).containsExactlyInAnyOrder(MALE, FEMALE);
        assertThat(match.teamB()).extracting(MatchCandidate::gender).containsExactlyInAnyOrder(MALE, FEMALE);
    }

    @Test
    void 혼복인데_남녀가_2명씩_안_되면_매칭_안_됨() {
        List<MatchCandidate> all = List.of(
                c(MALE, 1200, 40, MIXED_DOUBLES), c(MALE, 1200, 30, MIXED_DOUBLES),
                c(MALE, 1200, 20, MIXED_DOUBLES), c(FEMALE, 1200, 10, MIXED_DOUBLES));

        assertThat(Matcher.findMatch(all, NOW)).isEmpty();
    }

    @Test
    void 같은_모드를_고른_사람끼리만_매칭된다() {
        List<MatchCandidate> all = List.of(
                c(MALE, 1200, 40, MEN_DOUBLES), c(MALE, 1200, 30, MEN_DOUBLES),
                c(MALE, 1200, 20, MEN_DOUBLES), c(MALE, 1200, 10, ANY));

        assertThat(Matcher.findMatch(all, NOW)).isEmpty();
    }

    @Test
    void 여러_모드가_가능하면_MMR_차이가_작은_모드_같으면_구체적인_모드() {
        // 남자 4명이 모두 남복·성별 무관 → 같은 4명이므로 남복
        List<MatchCandidate> men = List.of(
                c(MALE, 1200, 40, MEN_DOUBLES, ANY), c(MALE, 1200, 30, MEN_DOUBLES, ANY),
                c(MALE, 1200, 20, MEN_DOUBLES, ANY), c(MALE, 1200, 10, MEN_DOUBLES, ANY));
        assertThat(Matcher.findMatch(men, NOW).map(Match::mode)).contains(MEN_DOUBLES);

        // 기준(혼복·성별 무관): 성별 무관 조합은 차이 150, 혼복 조합은 차이 30 → 혼복
        List<MatchCandidate> mixed = List.of(
                c(MALE, 1200, 100, MIXED_DOUBLES, ANY),
                c(MALE, 1350, 90, ANY), c(MALE, 1340, 80, ANY), c(MALE, 1330, 70, ANY),
                c(MALE, 1210, 30, MIXED_DOUBLES), c(FEMALE, 1220, 20, MIXED_DOUBLES), c(FEMALE, 1190, 10, MIXED_DOUBLES));
        Optional<Match> match = Matcher.findMatch(mixed, NOW);
        assertThat(match.map(Match::mode)).contains(MIXED_DOUBLES);
    }

    private static List<MatchCandidate> concat(MatchCandidate first, List<MatchCandidate> rest) {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(first), rest.stream()).toList();
    }
}
