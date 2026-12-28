package io.github.leejeongwoo1.badminton.game;

import java.util.List;
import java.util.Collection;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GamePlayerRepository extends JpaRepository<GamePlayer, GamePlayerId> {

    List<GamePlayer> findByGameId(Long gameId);

    List<GamePlayer> findByGameIdIn(Collection<Long> gameIds);

    boolean existsByGameIdAndUserId(Long gameId, Long userId);

    /** 결과가 확정된 게임 수 (GET /users/me의 gamesPlayed) */
    @Query("""
            select count(p) from GamePlayer p, Game g
             where g.id = p.gameId and p.userId = :userId
               and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.CONFIRMED
            """)
    long countConfirmedGames(@Param("userId") Long userId);

    /** 불참 신고된 참가자 표시 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update GamePlayer p set p.noShow = true where p.gameId = :gameId and p.userId in :userIds")
    int markNoShow(@Param("gameId") Long gameId, @Param("userIds") Collection<Long> userIds);

    /** 결과 확정 때 MMR 기록 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update GamePlayer p set p.mmrBefore = :before, p.mmrAfter = :after
             where p.gameId = :gameId and p.userId = :userId
            """)
    int recordMmr(@Param("gameId") Long gameId, @Param("userId") Long userId,
                  @Param("before") int before, @Param("after") int after);
}
