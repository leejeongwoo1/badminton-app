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
 * games 테이블. 매칭되면 WAITING_COURT로 만들어지고, 코트가 배정되는 순간 IN_PROGRESS.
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

    private Instant startedAt;
    private Instant endedAt;
    private Instant confirmedAt;

    @Column(name = "team_a_score")     // 자동 변환하면 team_ascore가 되므로 직접 지정
    private Integer teamAScore;

    @Column(name = "team_b_score")
    private Integer teamBScore;

    public static Game create(Long gymId, GameMode mode, Instant now) {
        Game game = new Game();
        game.gymId = gymId;
        game.mode = mode;
        game.status = GameStatus.WAITING_COURT;
        game.matchedAt = now;
        return game;
    }
}
