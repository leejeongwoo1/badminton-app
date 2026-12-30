package io.github.leejeongwoo1.badminton.checkin;

import java.time.LocalTime;

/** 운영 시간 판단 */
public final class OperatingHours {

    private OperatingHours() {
    }

    /**
     * open ~ close 사이인가.
     * - open < close : 평범한 경우 (06:00 ~ 22:00)
     * - open > close : 자정을 넘겨 운영 (18:00 ~ 02:00)
     * - open == close: 24시간 운영
     */
    public static boolean isOpen(LocalTime open, LocalTime close, LocalTime now) {
        if (open.equals(close)) {
            return true;
        }
        if (open.isBefore(close)) {
            return !now.isBefore(open) && now.isBefore(close);
        }
        return !now.isBefore(open) || now.isBefore(close);
    }

    /** 지금 운영 중이면 종료까지 남은 분(올림, 자정 넘김 지원), 운영 시간 밖이거나 24시간 운영이면 null */
    public static Integer minutesUntilClose(LocalTime open, LocalTime close, LocalTime now) {
        if (open.equals(close) || !isOpen(open, close, now)) {
            return null;
        }
        long seconds = Math.floorMod(close.toSecondOfDay() - now.toSecondOfDay(), 24 * 60 * 60);
        return (int) ((seconds + 59) / 60);
    }
}
