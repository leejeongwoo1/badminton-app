package io.github.leejeongwoo1.badminton.game;

public enum Team {
    A, B;

    public Team opponent() {
        return this == A ? B : A;
    }
}
