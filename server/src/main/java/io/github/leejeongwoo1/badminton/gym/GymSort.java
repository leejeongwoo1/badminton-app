package io.github.leejeongwoo1.badminton.gym;

import java.util.Locale;
import java.util.Optional;

/** 주변 체육관 목록 정렬: distance = 가까운 순, people = 사람 많은 순 (같으면 가까운 순) */
public enum GymSort {
    DISTANCE,
    PEOPLE;

    /** 쿼리 값(distance·people, 대소문자 무시). 모르는 값이면 empty */
    public static Optional<GymSort> parse(String value) {
        for (GymSort sort : values()) {
            if (sort.name().equals(value.trim().toUpperCase(Locale.ROOT))) {
                return Optional.of(sort);
            }
        }
        return Optional.empty();
    }
}
