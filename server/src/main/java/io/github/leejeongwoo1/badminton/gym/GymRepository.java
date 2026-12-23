package io.github.leejeongwoo1.badminton.gym;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GymRepository extends JpaRepository<Gym, Long> {

    /** 위도·경도가 주어진 범위 안에 있는 체육관이 하나라도 있는가 (중복 등록 확인용) */
    boolean existsByLatitudeBetweenAndLongitudeBetween(
            BigDecimal minLatitude, BigDecimal maxLatitude,
            BigDecimal minLongitude, BigDecimal maxLongitude);

    /**
     * 체육관 행 잠금 (SELECT ... FOR UPDATE). 트랜잭션이 끝날 때까지 같은 체육관을 잠그려는 다른 요청은 기다린다.
     * 매칭·코트 배정·게임 해체를 체육관 단위로 한 번에 하나씩만 실행하려고 쓴다 (서버가 여러 대여도 동작).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Gym g where g.id = :id")
    Optional<Gym> lockById(@Param("id") Long id);
}
