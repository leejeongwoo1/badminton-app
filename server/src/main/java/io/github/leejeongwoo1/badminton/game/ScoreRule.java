package io.github.leejeongwoo1.badminton.game;

/**
 * 21점 랠리 스코어 규칙 (API 명세 5장).
 * - 이긴 쪽 21점 & 진 쪽 19점 이하
 * - 20:20 이후에는 2점 차 (22:20 … 30:28)
 * - 29:29 이후에는 30점을 먼저 낸 쪽 (30:29)
 */
public final class ScoreRule {

    private ScoreRule() {
    }

    public static boolean isValid(int teamA, int teamB) {
        int winner = Math.max(teamA, teamB);
        int loser = Math.min(teamA, teamB);
        if (loser < 0 || winner == loser) {
            return false;
        }
        if (winner == 21) {
            return loser <= 19;
        }
        if (winner == 30 && loser == 29) {
            return true;
        }
        return winner >= 22 && winner <= 30 && loser >= 20 && winner - loser == 2;
    }
}
