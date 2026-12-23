package io.github.leejeongwoo1.badminton.game;

/**
 * MMR 변화량 (Elo, K=32, 승패만 반영).
 * 두 팀의 평균 MMR로 기대 승률을 구하고, 같은 팀 2명은 같은 변화량을 받는다.
 * 팀 B의 변화량 = −(팀 A의 변화량) → 전체 MMR 합이 변하지 않는다.
 */
public final class MmrCalculator {

    static final int K = 32;

    private MmrCalculator() {
    }

    /** 팀 A 한 명당 MMR 변화량 (팀 B는 부호만 반대) */
    public static int teamADelta(double teamAAverage, double teamBAverage, boolean teamAWon) {
        double expectedA = 1.0 / (1.0 + Math.pow(10, (teamBAverage - teamAAverage) / 400.0));
        return (int) Math.round(K * ((teamAWon ? 1.0 : 0.0) - expectedA));
    }
}
