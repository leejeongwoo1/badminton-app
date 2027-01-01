package io.github.leejeongwoo1.badminton.game;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * games 테이블. 매칭되면 CONFIRMING(팀 확인 중)으로 만들어지고, 4명이 모두 확인하면 WAITING_COURT,
 * 코트가 배정되는 순간 IN_PROGRESS,
 * 누군가 승패를 처음 고르면 ENDED, 집계가 끝나면 CONFIRMED 또는 VOIDED.
 * 상태 변경은 GameRepository의 조건부 UPDATE로만 한다.
 */
@Entity
@Table(name = "games")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Game {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long gymId;

    private Long courtId;              // 코트 대기 중이면 null

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GameMode mode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GameStatus status;

    @Column(nullable = false, updatable = false)
    private Instant matchedAt;

    /** 4명이 모두 확인한 시각 = 코트 대기 줄에 선 시각 (줄 순서). 확인 전이면 null */
    private Instant teamConfirmedAt;

    private Instant startedAt;
    private Instant endedAt;
    private Instant confirmedAt;

    /** 확정(CONFIRMED)된 게임의 이긴 팀. 점수는 저장하지 않는다 */
    @Enumerated(EnumType.STRING)
    private Team winnerTeam;

    public static Game create(Long gymId, GameMode mode, Instant now) {
        Game game = new Game();
        game.gymId = gymId;
        game.mode = mode;
        game.status = GameStatus.CONFIRMING;
        game.matchedAt = now;
        return game;
    }
}
