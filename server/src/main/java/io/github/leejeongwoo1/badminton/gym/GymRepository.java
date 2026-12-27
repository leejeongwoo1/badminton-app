package io.github.leejeongwoo1.badminton.gym;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GymRepository extends JpaRepository<Gym, Long> {

    /** 위도·경도가 주어진 범위 안에 해당 상태(대기·승인)의 체육관이 하나라도 있는가 (중복 등록 확인용, 반려된 건 빼고) */
    boolean existsByLatitudeBetweenAndLongitudeBetweenAndStatusIn(
            BigDecimal minLatitude, BigDecimal maxLatitude,
            BigDecimal minLongitude, BigDecimal maxLongitude,
            Collection<GymApprovalStatus> statuses);

    Optional<Gym> findByIdAndStatus(Long id, GymApprovalStatus status);

    boolean existsByIdAndStatus(Long id, GymApprovalStatus status);

    /** 상태 바꾸기 (조건부 UPDATE): 지금 상태가 from일 때만 to로. 바뀐 행 수(0이면 이미 처리됨) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Gym g set g.status = :to where g.id = :id and g.status = :from")
    int changeStatus(@Param("id") Long id, @Param("from") GymApprovalStatus from, @Param("to") GymApprovalStatus to);

    /** 관리자 목록: 상태별 (대기는 오래된 신청부터) */
    List<Gym> findByStatusOrderByCreatedAtAscIdAsc(GymApprovalStatus status, Limit limit);

    List<Gym> findByStatusOrderByCreatedAtDescIdDesc(GymApprovalStatus status, Limit limit);

    /** 내가 신청한 체육관 (최근 순) */
    List<Gym> findByCreatedByOrderByCreatedAtDescIdDesc(Long createdBy);

    /**
     * 체육관 행 잠금 (SELECT ... FOR UPDATE). 트랜잭션이 끝날 때까지 같은 체육관을 잠그려는 다른 요청은 기다린다.
     * 매칭·코트 배정·게임 해체를 체육관 단위로 한 번에 하나씩만 실행하려고 쓴다 (서버가 여러 대여도 동작).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from Gym g where g.id = :id")
    Optional<Gym> lockById(@Param("id") Long id);

    /** 위도·경도 사각형 범위 안의 체육관 (주변 목록: 사각형으로 먼저 거르고 실제 거리는 서비스에서 계산) */
    List<Gym> findByLatitudeBetweenAndLongitudeBetweenAndStatus(
            BigDecimal minLatitude, BigDecimal maxLatitude,
            BigDecimal minLongitude, BigDecimal maxLongitude,
            GymApprovalStatus status);

    /** 이름에 검색어가 들어간 체육관 (대소문자 무시). pattern은 %·_를 이스케이프(\\)한 '%검색어%' */
    /** 승인된 체육관만 */
    @Query("select g from Gym g where g.status = io.github.leejeongwoo1.badminton.gym.GymApprovalStatus.APPROVED"
            + " and lower(g.name) like lower(:pattern) escape '\\' order by g.name, g.id")
    List<Gym> searchByName(@Param("pattern") String pattern, Limit limit);
}
