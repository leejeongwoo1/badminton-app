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
}
