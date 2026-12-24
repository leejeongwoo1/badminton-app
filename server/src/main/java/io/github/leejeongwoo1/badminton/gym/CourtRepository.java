package io.github.leejeongwoo1.badminton.gym;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourtRepository extends JpaRepository<Court, Long> {

    /** 체육관의 코트 목록을 번호 순서대로 */
    List<Court> findByGymIdOrderByCourtNumber(Long gymId);

    /** 체육관의 빈 코트, 번호 순서대로 */
    @Query("""
            select c from Court c
             where c.gym.id = :gymId and c.status = io.github.leejeongwoo1.badminton.gym.CourtStatus.AVAILABLE
             order by c.courtNumber
            """)
    List<Court> findAvailable(@Param("gymId") Long gymId);

    /** 코트 사용 시작: AVAILABLE → IN_USE */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Court c set c.status = io.github.leejeongwoo1.badminton.gym.CourtStatus.IN_USE
             where c.id = :id and c.status = io.github.leejeongwoo1.badminton.gym.CourtStatus.AVAILABLE
            """)
    int occupy(@Param("id") Long id);

    /** 코트 반납: IN_USE → AVAILABLE */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Court c set c.status = io.github.leejeongwoo1.badminton.gym.CourtStatus.AVAILABLE
             where c.id = :id and c.status = io.github.leejeongwoo1.badminton.gym.CourtStatus.IN_USE
            """)
    int release(@Param("id") Long id);

    /** 체육관별 코트 수 */
    @Query("""
            select new io.github.leejeongwoo1.badminton.gym.GymCount(c.gym.id, count(c))
            from Court c where c.gym.id in :gymIds group by c.gym.id
            """)
    List<GymCount> countByGymIds(@Param("gymIds") Collection<Long> gymIds);
}
