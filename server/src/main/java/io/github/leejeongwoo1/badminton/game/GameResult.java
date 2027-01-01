package io.github.leejeongwoo1.badminton.game;

/** 참가자가 고른 우리 팀 결과 (이겼어요 / 졌어요) */
public enum GameResult {
    WIN,
    LOSS;

    /** 이 결과를 고른 사람이 team에 있을 때, 이긴 팀 */
    public Team winnerFor(Team team) {
        return this == WIN ? team : team.opponent();
    }
}
