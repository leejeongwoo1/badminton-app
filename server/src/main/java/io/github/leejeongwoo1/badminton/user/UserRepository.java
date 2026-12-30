package io.github.leejeongwoo1.badminton.user;

import java.time.Instant;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 인터페이스만 선언하면 Spring Data JPA가 구현체를 만들어준다.
 * 메서드 이름(existsByEmail)만 보고 SQL을 자동 생성한다.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    boolean existsByNickname(String nickname);

    Optional<User> findByEmail(String email);

    /** MMR 갱신 전에 사용자 행 잠금 (번호 순서로 잠가 교착 방지) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id in :ids order by u.id")
    List<User> lockAllById(@Param("ids") Collection<Long> ids);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.mmr = :mmr where u.id = :id")
    int updateMmr(@Param("id") Long id, @Param("mmr") int mmr);

    /**
     * 탈퇴 = 익명화. 체크인 중이 아니고 아직 탈퇴하지 않았을 때만 (조건부 UPDATE, 바뀐 행 0개면 탈퇴 불가)
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update User u set u.email = null, u.nickname = null, u.passwordHash = null, u.birthYear = null,
                          u.deletedAt = :now
            where u.id = :id and u.deletedAt is null
              and not exists (select c.id from CheckIn c where c.userId = :id and c.checkedOutAt is null)
            """)
    int anonymize(@Param("id") Long id, @Param("now") Instant now);

    /** access 토큰 검사용: 있고 탈퇴하지 않은 사용자인지 */
    boolean existsByIdAndDeletedAtIsNull(Long id);

    /** 이 역할의 (탈퇴 안 한) 사용자 id. 새 체육관 신청 푸시를 ADMIN에게 보낼 때 */
    @Query("select u.id from User u where u.role = :role and u.deletedAt is null order by u.id")
    List<Long> findIdsByRole(@Param("role") Role role);
}
