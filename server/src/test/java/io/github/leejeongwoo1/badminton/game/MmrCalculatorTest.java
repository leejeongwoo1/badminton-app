package io.github.leejeongwoo1.badminton.game;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MmrCalculatorTest {

    @Test
    void 비슷한_팀끼리면_K의_절반만큼_오간다() {
        assertThat(MmrCalculator.teamADelta(1200, 1200, true)).isEqualTo(16);
        assertThat(MmrCalculator.teamADelta(1200, 1200, false)).isEqualTo(-16);
    }

    @Test
    void 강한_팀을_이기면_더_많이_오르고_약한_팀을_이기면_적게_오른다() {
        int upset = MmrCalculator.teamADelta(1000, 1400, true);      // 약한 팀 A가 강한 팀 B를 이김
        int expected = MmrCalculator.teamADelta(1400, 1000, true);   // 강한 팀 A가 약한 팀 B를 이김

        assertThat(upset).isEqualTo(29);
        assertThat(expected).isEqualTo(3);
        assertThat(upset).isLessThanOrEqualTo(MmrCalculator.K);
    }

    @Test
    void 두_팀의_변화량_합은_0() {
        // 팀 B 변화량 = −팀 A 변화량이고, 팀 B 입장에서 계산해도 같다
        assertThat(MmrCalculator.teamADelta(1300, 1100, false))
                .isEqualTo(-MmrCalculator.teamADelta(1100, 1300, true));
    }
}
