package io.github.leejeongwoo1.badminton.checkin;

import io.github.leejeongwoo1.badminton.gym.GymCount;
import io.github.leejeongwoo1.badminton.gym.GymMemberProfile;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    /**
     * 마지막 활동이 threshold보다 오래된 진행 중 체크인을 잠그면서 조회 (SELECT ... FOR UPDATE).
     * 잠근 행은 트랜잭션이 끝날 때까지 다른 요청이 바꿀 수 없으므로, 이어서 이 행들만 체크아웃하면 된다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select c from CheckIn c
             where c.checkedOutAt is null and c.status in :statuses and c.lastActiveAt < :threshold
            """)
    List<CheckIn> lockInactive(@Param("statuses") Collection<CheckInStatus> statuses,
                               @Param("threshold") Instant threshold);

    /** 지정한 체크인들을 체크아웃 (lockInactive로 잠근 뒤에 사용) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CheckIn c
               set c.status = io.github.leejeongwoo1.badminton.checkin.CheckInStatus.CHECKED_OUT, c.checkedOutAt = :now
             where c.id in :ids and c.checkedOutAt is null
            """)
    int checkOutAll(@Param("ids") Collection<Long> ids, @Param("now") Instant now);

    /** 매칭 시작: RESTING → QUEUED, 마지막 활동 갱신 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CheckIn c
               set c.status = io.github.leejeongwoo1.badminton.checkin.CheckInStatus.QUEUED, c.lastActiveAt = :now
             where c.id = :id and c.status = io.github.leejeongwoo1.badminton.checkin.CheckInStatus.RESTING
            """)
    int startQueue(@Param("id") Long id, @Param("now") Instant now);

    /** 여러 체크인의 상태를 from → to로. 바뀐 행 수를 돌려준다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CheckIn c set c.status = :to where c.id in :ids and c.status = :from")
    int changeStatus(@Param("ids") Collection<Long> ids,
                     @Param("from") CheckInStatus from,
                     @Param("to") CheckInStatus to);

    /** 게임 시작: MATCHED → PLAYING, 마지막 활동 갱신 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CheckIn c
               set c.status = io.github.leejeongwoo1.badminton.checkin.CheckInStatus.PLAYING, c.lastActiveAt = :now
             where c.id in :ids and c.status = io.github.leejeongwoo1.badminton.checkin.CheckInStatus.MATCHED
            """)
    int startPlaying(@Param("ids") Collection<Long> ids, @Param("now") Instant now);

    /** 마지막 활동이 threshold보다 오래된, 지정한 상태의 진행 중 체크인 (사용자 번호) */
    @Query("""
            select c.userId from CheckIn c
             where c.checkedOutAt is null and c.status in :statuses and c.lastActiveAt < :threshold
            """)
    List<Long> findInactiveUserIds(@Param("statuses") Collection<CheckInStatus> statuses,
                                   @Param("threshold") Instant threshold);

    /** 사용자들의 진행 중 체크인 상태를 from → to로 (게임 참가자 처리용). 바뀐 행 수를 돌려준다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CheckIn c set c.status = :to
             where c.userId in :userIds and c.checkedOutAt is null and c.status = :from
            """)
    int changeStatusOfUsers(@Param("userIds") Collection<Long> userIds,
                            @Param("from") CheckInStatus from,
                            @Param("to") CheckInStatus to);

    List<CheckIn> findByUserIdInAndCheckedOutAtIsNull(Collection<Long> userIds);

    /** 체육관별 지금 체크인한 인원 (체크아웃 안 한 체크인) */
    @Query("""
            select new io.github.leejeongwoo1.badminton.gym.GymCount(c.gymId, count(c))
            from CheckIn c where c.gymId in :gymIds and c.checkedOutAt is null group by c.gymId
            """)
    List<GymCount> countActiveByGymIds(@Param("gymIds") Collection<Long> gymIds);

    /** 체육관별 지금 체크인한 사람의 급수·출생연도 (체육관 카드의 인원·주 급수·주 연령대) */
    @Query("""
            select new io.github.leejeongwoo1.badminton.gym.GymMemberProfile(c.gymId, u.grade, u.birthYear)
            from CheckIn c join User u on u.id = c.userId
            where c.gymId in :gymIds and c.checkedOutAt is null
            """)
    List<GymMemberProfile> findActiveMemberProfiles(@Param("gymIds") Collection<Long> gymIds);
}
