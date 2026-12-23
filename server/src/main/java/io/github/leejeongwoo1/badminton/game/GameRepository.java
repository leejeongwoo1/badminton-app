package io.github.leejeongwoo1.badminton.game;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GameRepository extends JpaRepository<Game, Long> {

    /** 코트를 기다리는 게임들, 먼저 매칭된 순서대로 */
    List<Game> findByGymIdAndStatusOrderByMatchedAtAscIdAsc(Long gymId, GameStatus status);

    /** 코트를 기다리는 게임이 있는 체육관 (스케줄러용) */
    @Query("select distinct g.gymId from Game g where g.status = :status")
    List<Long> findGymIdsWithStatus(@Param("status") GameStatus status);

    /** 코트 배정 = 게임 시작: WAITING_COURT → IN_PROGRESS */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Game g
               set g.status = io.github.leejeongwoo1.badminton.game.GameStatus.IN_PROGRESS,
                   g.courtId = :courtId, g.startedAt = :now
             where g.id = :id and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.WAITING_COURT
            """)
    int start(@Param("id") Long id, @Param("courtId") Long courtId, @Param("now") Instant now);

    /** 게임 해체 (코트 대기 중 참가자 이탈): WAITING_COURT → CANCELLED */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Game g
               set g.status = io.github.leejeongwoo1.badminton.game.GameStatus.CANCELLED
             where g.id = :id and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.WAITING_COURT
            """)
    int dissolve(@Param("id") Long id);
}
