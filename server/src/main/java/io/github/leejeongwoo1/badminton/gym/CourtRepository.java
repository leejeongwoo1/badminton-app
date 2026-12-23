package io.github.leejeongwoo1.badminton.gym;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourtRepository extends JpaRepository<Court, Long> {

    /** 체육관의 코트 목록을 번호 순서대로 */
    List<Court> findByGymIdOrderByCourtNumber(Long gymId);
}