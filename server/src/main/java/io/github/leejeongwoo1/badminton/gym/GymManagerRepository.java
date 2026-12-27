package io.github.leejeongwoo1.badminton.gym;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GymManagerRepository extends JpaRepository<GymManager, GymManagerId> {

    /** 회원 탈퇴: 관리자 권한을 모두 뗀다 (체육관 자체는 다른 사람이 쓰므로 남김) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "DELETE FROM gym_managers WHERE user_id = :userId", nativeQuery = true)
    int deleteByUserId(@Param("userId") Long userId);
}
