package io.github.leejeongwoo1.badminton.game;

import java.time.Instant;
import java.util.List;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GameRepository extends JpaRepository<Game, Long> {

    /** 상태가 status인 게임들, 먼저 매칭된 순서대로 */
    List<Game> findByGymIdAndStatusOrderByMatchedAtAscIdAsc(Long gymId, GameStatus status);

    /** 코트 대기 줄: 4명 확인이 끝난 순서대로 */
    @Query("""
            select g from Game g
             where g.gymId = :gymId and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.WAITING_COURT
             order by g.teamConfirmedAt, g.id
            """)
    List<Game> findCourtQueue(@Param("gymId") Long gymId);

    /** 4명 모두 확인 = 코트 대기 줄에 서기: CONFIRMING → WAITING_COURT */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Game g
               set g.status = io.github.leejeongwoo1.badminton.game.GameStatus.WAITING_COURT, g.teamConfirmedAt = :now
             where g.id = :id and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.CONFIRMING
            """)
    int joinCourtQueue(@Param("id") Long id, @Param("now") Instant now);

    /** 스케줄러: 팀 확인 중인데 matched_at이 threshold보다 이전인 게임 (확인 시간 초과) */
    @Query("""
            select g.id from Game g
             where g.status = io.github.leejeongwoo1.badminton.game.GameStatus.CONFIRMING and g.matchedAt < :threshold
             order by g.id
            """)
    List<Long> findIdsConfirmingMatchedBefore(@Param("threshold") Instant threshold);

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

    /** 팀 해산 (확인 단계·코트 대기 중 참가자 이탈): CONFIRMING·WAITING_COURT → CANCELLED */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Game g
               set g.status = io.github.leejeongwoo1.badminton.game.GameStatus.CANCELLED
             where g.id = :id and g.status in (io.github.leejeongwoo1.badminton.game.GameStatus.CONFIRMING,
                                               io.github.leejeongwoo1.badminton.game.GameStatus.WAITING_COURT)
            """)
    int dissolve(@Param("id") Long id);

    @Query("select g.gymId from Game g where g.id = :id")
    Optional<Long> findGymIdById(@Param("id") Long id);

    /** 게임 행 잠금 (승패 제출·확정을 게임마다 하나씩) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Game g where g.id = :id")
    Optional<Game> lockById(@Param("id") Long id);

    /** 처음 고른 승패 = 게임 종료: IN_PROGRESS → ENDED */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Game g set g.status = io.github.leejeongwoo1.badminton.game.GameStatus.ENDED, g.endedAt = :now
             where g.id = :id and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.IN_PROGRESS
            """)
    int end(@Param("id") Long id, @Param("now") Instant now);

    /** 결과 확정: ENDED → CONFIRMED + 이긴 팀 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Game g
               set g.status = io.github.leejeongwoo1.badminton.game.GameStatus.CONFIRMED, g.confirmedAt = :now, g.winnerTeam = :winner
             where g.id = :id and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.ENDED
            """)
    int confirm(@Param("id") Long id, @Param("winner") Team winner, @Param("now") Instant now);

    /** 그 밖의 상태 전이 (VOIDED, CANCELLED): 지금 상태가 from 중 하나일 때만 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Game g set g.status = :to where g.id = :id and g.status in :from")
    int transition(@Param("id") Long id, @Param("from") Collection<GameStatus> from, @Param("to") GameStatus to);

    /** 스케줄러: 상태가 status이고 ended_at이 threshold보다 이전인 게임 */
    @Query("select g.id from Game g where g.status = :status and g.endedAt < :threshold order by g.id")
    List<Long> findIdsEndedBefore(@Param("status") GameStatus status, @Param("threshold") Instant threshold);

    /** 스케줄러: 진행 중이고 started_at이 threshold보다 이전인 게임 (방치) */
    @Query("select g.id from Game g where g.status = io.github.leejeongwoo1.badminton.game.GameStatus.IN_PROGRESS and g.startedAt < :threshold order by g.id")
    List<Long> findIdsInProgressStartedBefore(@Param("threshold") Instant threshold);

    long countByGymIdAndStatus(Long gymId, GameStatus status);

    /** 사용자가 since 이후 매칭된 게임 중 상태가 statuses인 것, 최근 매칭 순 (/me/current의 lastGame) */
    @Query("""
            select g from Game g, GamePlayer p
             where p.gameId = g.id and p.userId = :userId and g.matchedAt >= :since and g.status in :statuses
             order by g.matchedAt desc, g.id desc
            """)
    List<Game> findRecentByPlayer(@Param("userId") Long userId, @Param("since") Instant since,
                                  @Param("statuses") Collection<GameStatus> statuses, Pageable pageable);

    /** 승패를 모으는 중(ENDED)인데 이 사용자가 아직 안 고른 게임, 최근 종료 순 (/me/current의 pendingResultGameId) */
    @Query("""
            select g.id from Game g, GamePlayer p
             where p.gameId = g.id and p.userId = :userId and g.matchedAt >= :since
               and g.status = io.github.leejeongwoo1.badminton.game.GameStatus.ENDED and p.reportedResult is null
             order by g.endedAt desc, g.id desc
            """)
    List<Long> findPendingResultGameIds(@Param("userId") Long userId, @Param("since") Instant since, Pageable pageable);
}
