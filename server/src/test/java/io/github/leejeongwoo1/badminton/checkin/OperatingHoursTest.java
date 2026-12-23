package io.github.leejeongwoo1.badminton.checkin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class OperatingHoursTest {

    @Test
    void 평범한_운영시간() {
        LocalTime open = LocalTime.of(6, 0), close = LocalTime.of(22, 0);
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(6, 0))).isTrue();
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(21, 59))).isTrue();
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(22, 0))).isFalse();
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(5, 59))).isFalse();
    }

    @Test
    void 자정을_넘기는_운영시간() {
        LocalTime open = LocalTime.of(18, 0), close = LocalTime.of(2, 0);
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(23, 0))).isTrue();
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(1, 0))).isTrue();
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(3, 0))).isFalse();
        assertThat(OperatingHours.isOpen(open, close, LocalTime.of(12, 0))).isFalse();
    }

    @Test
    void 여는시각과_닫는시각이_같으면_24시간() {
        LocalTime t = LocalTime.MIDNIGHT;
        assertThat(OperatingHours.isOpen(t, t, LocalTime.of(3, 0))).isTrue();
    }
}
