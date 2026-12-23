package io.github.leejeongwoo1.badminton.game;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScoreRuleTest {

    @ParameterizedTest(name = "{0}:{1} 유효")
    @CsvSource({"21,0", "21,19", "19,21", "22,20", "20,22", "29,27", "30,28", "30,29", "29,30"})
    void 규칙에_맞는_점수(int a, int b) {
        assertThat(ScoreRule.isValid(a, b)).isTrue();
    }

    @ParameterizedTest(name = "{0}:{1} 무효")
    @CsvSource({"21,20", "20,18", "21,21", "23,20", "25,20", "22,21", "30,30", "31,29", "30,27", "0,0", "-1,21", "22,19"})
    void 규칙에_맞지_않는_점수(int a, int b) {
        assertThat(ScoreRule.isValid(a, b)).isFalse();
    }
}
