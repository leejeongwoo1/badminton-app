package io.github.leejeongwoo1.badminton.game;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/** game_players 복합키 (game_id + user_id) */
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class GamePlayerId implements Serializable {

    private Long gameId;
    private Long userId;
}
