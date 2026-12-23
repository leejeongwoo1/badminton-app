package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.user.Gender;

/**
 * 게임 모드. 선언 순서 = 같은 조건일 때 고르는 우선순위 (구체적인 모드가 '성별 무관'보다 먼저)
 */
public enum GameMode {
    MEN_DOUBLES,     // 남복: 4명 모두 남자
    WOMEN_DOUBLES,   // 여복: 4명 모두 여자
    MIXED_DOUBLES,   // 혼복: 팀마다 남녀 1명씩
    ANY;             // 성별 무관: 성별 구성 제한 없음, MMR로만 균형

    /** 이 성별의 사용자가 이 모드를 고를 수 있는가 */
    public boolean allows(Gender gender) {
        return switch (this) {
            case MEN_DOUBLES -> gender == Gender.MALE;
            case WOMEN_DOUBLES -> gender == Gender.FEMALE;
            case MIXED_DOUBLES, ANY -> true;
        };
    }
}
