package io.github.leejeongwoo1.badminton.game;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GamePlayerRepository extends JpaRepository<GamePlayer, GamePlayerId> {

    List<GamePlayer> findByGameId(Long gameId);
}
