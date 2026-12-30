package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.checkin.OperatingHours;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 체육관 카드의 계산 값: 혼잡도, 주 급수, 주 연령대, 종료 임박 */
@Component
public class GymCrowdStats {

    /** 주 연령대는 출생연도를 아는 체크인 인원이 이만큼 이상일 때만 보여 준다 (적으면 누구인지 짐작할 수 있어서) */
    public static final int MIN_PEOPLE_FOR_AGE_GROUP = 10;
    /** 종료까지 이 시간(분) 이내면 '곧 종료' */
    public static final int CLOSING_SOON_MINUTES = 60;

    private final CongestionProperties properties;

    public GymCrowdStats(CongestionProperties properties) {
        this.properties = properties;
    }

    /** 코트 1면당 인원으로 혼잡도. 코트가 없으면 사람이 있을 때 BUSY */
    public Congestion congestion(long people, long courts) {
        if (courts <= 0) {
            return people > 0 ? Congestion.BUSY : Congestion.QUIET;
        }
        double perCourt = (double) people / courts;
        if (perCourt < properties.quietBelow()) {
            return Congestion.QUIET;
        }
        return perCourt <= properties.busyAbove() ? Congestion.NORMAL : Congestion.BUSY;
    }

    /** 가장 많은 급수 (같으면 높은 급수). 아무도 없으면 null */
    public static Grade mainGrade(Collection<Grade> grades) {
        return mostCommon(grades, Comparator.<Grade>naturalOrder());
    }

    /**
     * 가장 많은 연령 구간 (예: "20대 후반", 같으면 어린 구간). 출생연도를 아는 사람이 10명 미만이면 null.
     * 나이 = 올해 - 출생연도, 끝자리 0~3 초반 / 4~6 중반 / 7~9 후반
     */
    public static String mainAgeGroup(Collection<Integer> birthYears, int currentYear) {
        var ages = birthYears.stream().filter(Objects::nonNull).map(y -> currentYear - y).toList();
        if (ages.size() < MIN_PEOPLE_FOR_AGE_GROUP) {
            return null;
        }
        // 구간 번호 = 10대 단위 * 3 + (초반 0 / 중반 1 / 후반 2): 작을수록 어린 구간
        Integer bucket = mostCommon(ages.stream().map(GymCrowdStats::ageBucket).toList(),
                Comparator.<Integer>reverseOrder());
        return (bucket / 3) * 10 + "대 " + switch (bucket % 3) {
            case 0 -> "초반";
            case 1 -> "중반";
            default -> "후반";
        };
    }

    /** 지금 운영 중이고 종료까지 60분 이내면 남은 분(1~60, 올림), 아니면 null */
    public static Integer closingInMinutes(LocalTime open, LocalTime close, LocalTime now) {
        Integer minutes = OperatingHours.minutesUntilClose(open, close, now);
        return minutes != null && minutes <= CLOSING_SOON_MINUTES ? minutes : null;
    }

    private static int ageBucket(int age) {
        int part = age % 10;
        return (age / 10) * 3 + (part <= 3 ? 0 : part <= 6 ? 1 : 2);
    }

    /** 가장 많이 나온 값. 개수가 같으면 tieBreaker 순서에서 뒤쪽(큰 것) */
    private static <T> T mostCommon(Collection<T> values, Comparator<T> tieBreaker) {
        Map<T, Long> counts = values.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        return counts.entrySet().stream()
                .max(Map.Entry.<T, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey(tieBreaker)))
                .map(Map.Entry::getKey)
                .orElse(null);
    }
}
