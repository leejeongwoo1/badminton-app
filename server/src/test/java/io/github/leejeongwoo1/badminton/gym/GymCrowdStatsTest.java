package io.github.leejeongwoo1.badminton.gym;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 체육관 카드 계산 값 (스프링 없이 단위 테스트) */
class GymCrowdStatsTest {

    static final int YEAR = 2026;
    final GymCrowdStats stats = new GymCrowdStats(new CongestionProperties(6, 10));

    @Test
    void 혼잡도는_코트_1면당_6명_미만_QUIET_6에서_10명_NORMAL_10명_초과_BUSY() {
        assertThat(stats.congestion(11, 2)).isEqualTo(Congestion.QUIET);   // 5.5
        assertThat(stats.congestion(12, 2)).isEqualTo(Congestion.NORMAL);  // 6
        assertThat(stats.congestion(20, 2)).isEqualTo(Congestion.NORMAL);  // 10
        assertThat(stats.congestion(21, 2)).isEqualTo(Congestion.BUSY);    // 10.5
        assertThat(stats.congestion(0, 3)).isEqualTo(Congestion.QUIET);
    }

    @Test
    void 코트가_없으면_사람이_있을_때만_BUSY() {
        assertThat(stats.congestion(0, 0)).isEqualTo(Congestion.QUIET);
        assertThat(stats.congestion(1, 0)).isEqualTo(Congestion.BUSY);
    }

    @Test
    void 혼잡도_기준은_설정값을_따른다() {
        GymCrowdStats custom = new GymCrowdStats(new CongestionProperties(2, 4));
        assertThat(custom.congestion(3, 1)).isEqualTo(Congestion.NORMAL);
        assertThat(custom.congestion(5, 1)).isEqualTo(Congestion.BUSY);
    }

    @Test
    void 주_급수는_가장_많은_급수_같으면_높은_급수_없으면_null() {
        assertThat(GymCrowdStats.mainGrade(List.of(Grade.C, Grade.D, Grade.C))).isEqualTo(Grade.C);
        assertThat(GymCrowdStats.mainGrade(List.of(Grade.D, Grade.B))).isEqualTo(Grade.B);
        assertThat(GymCrowdStats.mainGrade(List.of())).isNull();
    }

    /** age살 n명의 출생연도 */
    static List<Integer> ages(int age, int n) {
        return Collections.nCopies(n, YEAR - age);
    }

    static List<Integer> concat(List<Integer>... lists) {
        List<Integer> all = new ArrayList<>();
        Arrays.stream(lists).forEach(all::addAll);
        return all;
    }

    @Test
    void 연령_구간은_끝자리_0에서3_초반_4에서6_중반_7에서9_후반() {
        assertThat(GymCrowdStats.mainAgeGroup(ages(23, 10), YEAR)).isEqualTo("20대 초반");
        assertThat(GymCrowdStats.mainAgeGroup(ages(24, 10), YEAR)).isEqualTo("20대 중반");
        assertThat(GymCrowdStats.mainAgeGroup(ages(26, 10), YEAR)).isEqualTo("20대 중반");
        assertThat(GymCrowdStats.mainAgeGroup(ages(27, 10), YEAR)).isEqualTo("20대 후반");
        assertThat(GymCrowdStats.mainAgeGroup(ages(30, 10), YEAR)).isEqualTo("30대 초반");
        assertThat(GymCrowdStats.mainAgeGroup(ages(19, 10), YEAR)).isEqualTo("10대 후반");
    }

    @Test
    void 주_연령대는_가장_많은_구간_같으면_어린_구간() {
        assertThat(GymCrowdStats.mainAgeGroup(concat(ages(28, 6), ages(41, 4)), YEAR)).isEqualTo("20대 후반");
        assertThat(GymCrowdStats.mainAgeGroup(concat(ages(35, 5), ages(31, 5)), YEAR)).isEqualTo("30대 초반");
    }

    @Test
    void 출생연도를_아는_사람이_10명_미만이면_null_출생연도_null은_빼고_센다() {
        assertThat(GymCrowdStats.mainAgeGroup(ages(28, 9), YEAR)).isNull();
        List<Integer> withUnknown = new ArrayList<>(ages(28, 9));
        withUnknown.add(null);
        assertThat(GymCrowdStats.mainAgeGroup(withUnknown, YEAR)).isNull();
        withUnknown.add(YEAR - 28);
        assertThat(GymCrowdStats.mainAgeGroup(withUnknown, YEAR)).isEqualTo("20대 후반");
    }

    @Test
    void 종료_60분_이내면_남은_분_아니면_null() {
        LocalTime open = LocalTime.of(6, 0);
        LocalTime close = LocalTime.of(22, 0);
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(20, 59))).isNull();   // 61분
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(21, 0))).isEqualTo(60);
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(21, 59, 30))).isEqualTo(1);   // 30초 → 올림
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(22, 0))).isNull();   // 이미 닫힘
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(5, 30))).isNull();   // 아직 안 엶
    }

    @Test
    void 자정을_넘겨_운영하면_자정_건너_남은_분_24시간_운영은_null() {
        LocalTime open = LocalTime.of(18, 0);
        LocalTime close = LocalTime.of(0, 30);
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(23, 45))).isEqualTo(45);
        assertThat(GymCrowdStats.closingInMinutes(open, close, LocalTime.of(0, 10))).isEqualTo(20);
        assertThat(GymCrowdStats.closingInMinutes(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, LocalTime.of(23, 59))).isNull();
    }
}
