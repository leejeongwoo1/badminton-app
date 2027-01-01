package io.github.leejeongwoo1.badminton.game;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** game_players: 게임 참가자 4명과 팀 */
@Entity
@Table(name = "game_players")
@IdClass(GamePlayerId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GamePlayer {

    @Id
    private Long gameId;

    @Id
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Team team;

    @Column(name = "is_no_show", nullable = false)
    private boolean noShow;

    /** 팀 확인("확인했어요")을 누른 시각 (안 눌렀으면 null) */
    private Instant teamConfirmedAt;

    /** 이 사람 때문에 팀이 해산됐으면 그 이유 (빠지기·확인 시간 초과·체크아웃) */
    @Enumerated(EnumType.STRING)
    private LeaveReason leftReason;

    private Integer mmrBefore;   // 결과 확정 때 채움
    private Integer mmrAfter;

    /** 이 참가자가 고른 우리 팀 결과 (안 골랐으면 null) */
    @Enumerated(EnumType.STRING)
    private GameResult reportedResult;

    private Instant reportedAt;

    public static GamePlayer create(Long gameId, Long userId, Team team) {
        GamePlayer player = new GamePlayer();
        player.gameId = gameId;
        player.userId = userId;
        player.team = team;
        return player;
    }
}
