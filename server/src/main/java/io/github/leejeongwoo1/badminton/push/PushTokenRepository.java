package io.github.leejeongwoo1.badminton.push;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface PushTokenRepository extends JpaRepository<PushToken, Long> {

    List<PushToken> findByUserIdIn(Collection<Long> userIds);

    /** 이 토큰을 가진 다른 사용자의 행 삭제 (같은 폰으로 계정을 바꾼 경우) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from PushToken p where p.token = :token and p.userId <> :userId")
    int deleteTokenOfOthers(@Param("token") String token, @Param("userId") Long userId);

    /** 사용자의 토큰 저장 (이미 있으면 교체) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO push_tokens (user_id, token, updated_at) VALUES (:userId, :token, :now)
            ON CONFLICT (user_id) DO UPDATE SET token = EXCLUDED.token, updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    void upsert(@Param("userId") Long userId, @Param("token") String token, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from PushToken p where p.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    /** FCM이 무효라고 한 토큰 삭제. 발송은 트랜잭션 밖(커밋 후)에서 하므로 여기서 트랜잭션을 연다 */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from PushToken p where p.token = :token")
    int deleteByToken(@Param("token") String token);
}
