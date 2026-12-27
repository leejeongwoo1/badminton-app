package io.github.leejeongwoo1.badminton.gym;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GymReviewRepository extends JpaRepository<GymReview, Long> {

    /** 체육관들의 이력 (최근 것부터). 체육관마다 첫 번째가 마지막 처리 */
    List<GymReview> findByGymIdInOrderByReviewedAtDescIdDesc(Collection<Long> gymIds);
}
