package io.github.leejeongwoo1.badminton.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * 로그인: 사용자의 토큰을 새로 저장하거나, 이미 있으면(다른 기기 로그인) 덮어쓴다.
     * INSERT ... ON CONFLICT라 같은 사용자가 동시에 로그인해도 행은 1개만 남는다.
     */
    @Modifying(clearAutomatically = true)
    @Query(value = """
            INSERT INTO refresh_tokens (user_id, token_hash, expires_at, issued_at)
            VALUES (:userId, :tokenHash, :expiresAt, :issuedAt)
            ON CONFLICT (user_id) DO UPDATE
                SET token_hash = EXCLUDED.token_hash,
                    expires_at = EXCLUDED.expires_at,
                    issued_at  = EXCLUDED.issued_at
            """, nativeQuery = true)
    void upsert(@Param("userId") Long userId, @Param("tokenHash") String tokenHash,
                @Param("expiresAt") Instant expiresAt, @Param("issuedAt") Instant issuedAt);

    /**
     * 재발급: "지금 그 토큰이고 아직 안 만료됐을 때만" 새 토큰으로 교체한다.
     * 같은 토큰으로 동시에 재발급하면 하나만 1을 받고 나머지는 0 → 401.
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE RefreshToken r
               SET r.tokenHash = :newHash, r.expiresAt = :expiresAt, r.issuedAt = :now
             WHERE r.tokenHash = :oldHash AND r.expiresAt > :now
            """)
    int rotate(@Param("oldHash") String oldHash, @Param("newHash") String newHash,
               @Param("expiresAt") Instant expiresAt, @Param("now") Instant now);

    /** 로그아웃: 사용자의 refresh 토큰 폐기 */
    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM RefreshToken r WHERE r.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}
