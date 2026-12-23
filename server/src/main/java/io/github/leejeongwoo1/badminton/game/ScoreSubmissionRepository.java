package io.github.leejeongwoo1.badminton.game;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScoreSubmissionRepository extends JpaRepository<ScoreSubmission, Long> {

    List<ScoreSubmission> findByGameId(Long gameId);

    Optional<ScoreSubmission> findByGameIdAndUserId(Long gameId, Long userId);

    boolean existsByGameIdAndUserId(Long gameId, Long userId);

    /** 내 점수 수정 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update ScoreSubmission s
               set s.teamAScore = :a, s.teamBScore = :b, s.updatedAt = :now
             where s.gameId = :gameId and s.userId = :userId
            """)
    int updateScore(@Param("gameId") Long gameId, @Param("userId") Long userId,
                    @Param("a") int teamAScore, @Param("b") int teamBScore, @Param("now") Instant now);
}
