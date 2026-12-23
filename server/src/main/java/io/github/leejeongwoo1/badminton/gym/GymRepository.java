package io.github.leejeongwoo1.badminton.gym;

import java.math.BigDecimal;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GymRepository extends JpaRepository<Gym, Long> {

    /** 위도·경도가 주어진 범위 안에 있는 체육관이 하나라도 있는가 (중복 등록 확인용) */
    boolean existsByLatitudeBetweenAndLongitudeBetween(
            BigDecimal minLatitude, BigDecimal maxLatitude,
            BigDecimal minLongitude, BigDecimal maxLongitude);
}