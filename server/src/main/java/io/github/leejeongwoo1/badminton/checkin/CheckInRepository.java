package io.github.leejeongwoo1.badminton.checkin;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CheckInRepository extends JpaRepository<CheckIn, Long> {

    /** 진행 중인 체크인 (체크아웃 안 한 것) */
    Optional<CheckIn> findByUserIdAndCheckedOutAtIsNull(Long userId);

    boolean existsByUserIdAndCheckedOutAtIsNull(Long userId);

    /** 조건부 체크아웃: 지금 상태가 allowed 중 하나일 때만. 바뀐 행 수(0 또는 1)를 돌려준다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CheckIn c
               set c.status = :checkedOut, c.checkedOutAt = :now
             where c.id = :id and c.status in :allowed
            """)
    int checkOut(@Param("id") Long id,
                 @Param("allowed") Collection<CheckInStatus> allowed,
                 @Param("checkedOut") CheckInStatus checkedOut,
                 @Param("now") Instant now);

    /** 마지막 활동이 threshold보다 오래된 진행 중 체크인을 한꺼번에 체크아웃 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CheckIn c
               set c.status = :checkedOut, c.checkedOutAt = :now
             where c.checkedOutAt is null
               and c.status in :allowed
               and c.lastActiveAt < :threshold
            """)
    int checkOutInactive(@Param("allowed") Collection<CheckInStatus> allowed,
                         @Param("checkedOut") CheckInStatus checkedOut,
                         @Param("threshold") Instant threshold,
                         @Param("now") Instant now);
}
