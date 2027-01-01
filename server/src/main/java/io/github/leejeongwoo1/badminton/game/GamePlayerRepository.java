package io.github.leejeongwoo1.badminton.game;

import java.time.Instant;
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

    /** 팀 확인 (1인 1회: 아직 안 눌렀을 때만 바뀐다) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update GamePlayer p set p.teamConfirmedAt = :now
             where p.gameId = :gameId and p.userId = :userId and p.teamConfirmedAt is null
            """)
    int confirmTeam(@Param("gameId") Long gameId, @Param("userId") Long userId, @Param("now") Instant now);

    /** 팀을 해산시킨 사람 기록 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update GamePlayer p set p.leftReason = :reason where p.gameId = :gameId and p.userId in :userIds")
    int markLeft(@Param("gameId") Long gameId, @Param("userIds") Collection<Long> userIds,
                 @Param("reason") LeaveReason reason);

    /** 불참 신고된 참가자 표시 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update GamePlayer p set p.noShow = true where p.gameId = :gameId and p.userId in :userIds")
    int markNoShow(@Param("gameId") Long gameId, @Param("userIds") Collection<Long> userIds);

    /** 승패 고르기 (1인 1회: 아직 안 골랐을 때만 바뀐다) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update GamePlayer p set p.reportedResult = :result, p.reportedAt = :now
             where p.gameId = :gameId and p.userId = :userId and p.reportedResult is null
            """)
    int report(@Param("gameId") Long gameId, @Param("userId") Long userId, @Param("result") GameResult result,
               @Param("now") Instant now);

    /** 결과 확정 때 MMR 기록 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update GamePlayer p set p.mmrBefore = :before, p.mmrAfter = :after
             where p.gameId = :gameId and p.userId = :userId
            """)
    int recordMmr(@Param("gameId") Long gameId, @Param("userId") Long userId,
                  @Param("before") int before, @Param("after") int after);
}
