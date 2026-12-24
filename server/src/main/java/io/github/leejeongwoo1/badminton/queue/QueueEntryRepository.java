package io.github.leejeongwoo1.badminton.queue;

import io.github.leejeongwoo1.badminton.matching.CandidateRow;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QueueEntryRepository extends JpaRepository<QueueEntry, Long> {

    Optional<QueueEntry> findFirstByCheckInIdAndStatusOrderByIdDesc(Long checkInId, QueueEntryStatus status);

    List<QueueEntry> findByGameId(Long gameId);

    /** 체육관의 매칭 대기자 (사용자 성별·MMR 포함), 오래 기다린 순서대로 */
    @Query("""
            select new io.github.leejeongwoo1.badminton.matching.CandidateRow(
                       q.id, c.id, u.id, u.gender, u.mmr, q.enqueuedAt)
              from QueueEntry q, CheckIn c, User u
             where q.checkInId = c.id and c.userId = u.id
               and c.gymId = :gymId
               and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.WAITING
               and c.status = io.github.leejeongwoo1.badminton.checkin.CheckInStatus.QUEUED
             order by q.enqueuedAt, q.id
            """)
    List<CandidateRow> findCandidates(@Param("gymId") Long gymId);

    /** 대기열 항목들의 모드 목록: [queueEntryId, GameMode] */
    @Query("select q.id, m from QueueEntry q join q.modes m where q.id in :ids")
    List<Object[]> findModes(@Param("ids") Collection<Long> ids);

    /** 매칭 대기자가 있는 체육관 (스케줄러용) */
    @Query("""
            select distinct c.gymId from QueueEntry q, CheckIn c
             where q.checkInId = c.id
               and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.WAITING
            """)
    List<Long> findGymIdsWithWaiting();

    /** 매칭 성사: WAITING → MATCHED. 바뀐 행 수가 요청 수와 다르면 그 사이 누가 취소한 것 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update QueueEntry q
               set q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.MATCHED,
                   q.gameId = :gameId, q.leftAt = :now
             where q.id in :ids and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.WAITING
            """)
    int markMatched(@Param("ids") Collection<Long> ids, @Param("gameId") Long gameId, @Param("now") Instant now);

    /** 매칭 취소 / 대기 중 체크아웃: WAITING → CANCELLED */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update QueueEntry q
               set q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.CANCELLED, q.leftAt = :now
             where q.checkInId = :checkInId
               and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.WAITING
            """)
    int cancelWaiting(@Param("checkInId") Long checkInId, @Param("now") Instant now);

    /** 게임 해체 시 나간 사람의 항목: MATCHED → CANCELLED */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update QueueEntry q
               set q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.CANCELLED, q.leftAt = :now
             where q.gameId = :gameId and q.checkInId = :checkInId
               and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.MATCHED
            """)
    int cancelMatched(@Param("gameId") Long gameId, @Param("checkInId") Long checkInId, @Param("now") Instant now);

    /** 게임 해체 시 남은 사람들: MATCHED → WAITING (enqueued_at은 그대로 → 원래 순번 유지) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update QueueEntry q
               set q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.WAITING,
                   q.gameId = null, q.leftAt = null
             where q.gameId = :gameId
               and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.MATCHED
            """)
    int returnToWaiting(@Param("gameId") Long gameId);

    /** 체육관에서 지금 매칭을 기다리는 사람 수 */
    @Query("""
            select count(q) from QueueEntry q, io.github.leejeongwoo1.badminton.checkin.CheckIn c
            where q.checkInId = c.id and c.gymId = :gymId
              and q.status = io.github.leejeongwoo1.badminton.queue.QueueEntryStatus.WAITING
            """)
    long countWaitingByGymId(@Param("gymId") Long gymId);
}
