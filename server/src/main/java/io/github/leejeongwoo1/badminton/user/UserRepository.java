package io.github.leejeongwoo1.badminton.user;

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
}
