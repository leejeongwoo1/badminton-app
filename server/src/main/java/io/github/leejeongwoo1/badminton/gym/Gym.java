package io.github.leejeongwoo1.badminton.gym;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity                                   // 이 클래스는 DB 테이블과 연결된다
@Table(name = "gyms")                     // 연결할 테이블 이름은 gyms
@Getter                                   // 각 필드 값을 꺼내는 메서드(getName() 등)를 자동으로 만들어줌
@NoArgsConstructor(access = AccessLevel.PROTECTED)   // JPA가 내부적으로 쓰는 빈 생성자
public class Gym {

    @Id                                                    // 이 필드가 주키(PK)
    @GeneratedValue(strategy = GenerationType.IDENTITY)    // 번호는 DB가 1, 2, 3… 자동으로 매김
    private Long id;

    @Column(nullable = false)
    private String name;                  // 체육관 이름

    @Column(nullable = false)
    private String address;               // 주소

    @Column(nullable = false)
    private BigDecimal latitude;          // 위도

    @Column(nullable = false)
    private BigDecimal longitude;         // 경도

    @Column(name = "auth_radius_m", nullable = false)
    private int authRadiusM;              // 체크인 인정 반경(미터)

    @Column(nullable = false)
    private LocalTime openTime;           // 여는 시각

    @Column(nullable = false)
    private LocalTime closeTime;          // 닫는 시각

    @Column(nullable = false)
    private Long createdBy;               // 등록(신청)한 사용자의 id

    /** 승인 상태 (V7). 신청하면 PENDING, ADMIN이 승인·반려. 바꿀 때는 GymRepository.changeStatus(조건부 UPDATE) */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GymApprovalStatus status;

    /** 대표번호 (ADMIN이 전화로 확인). V7 전에 등록된 체육관은 null */
    private String phone;

    @Column(nullable = false, updatable = false)   // updatable = false: 한 번 저장하면 수정 불가
    private Instant createdAt;            // 등록 시각

    /**
     * 체육관 등록 신청 (PENDING). ADMIN이 승인해야 목록·체크인에 나온다
     */
    public static Gym apply(String name, String address,
                            BigDecimal latitude, BigDecimal longitude,
                            int authRadiusM, LocalTime openTime, LocalTime closeTime,
                            String phone, Long createdBy) {
        Gym gym = new Gym();              // 빈 체육관 객체를 하나 만든다
        gym.name = name;                  // 받은 값을 하나씩 채운다
        gym.address = address;
        gym.latitude = latitude;
        gym.longitude = longitude;
        gym.authRadiusM = authRadiusM;
        gym.openTime = openTime;
        gym.closeTime = closeTime;
        gym.phone = phone;
        gym.createdBy = createdBy;
        gym.status = GymApprovalStatus.PENDING;
        gym.createdAt = Instant.now();    // 등록 시각은 받지 않고 "지금"으로 정한다
        return gym;                       // 다 채운 객체를 돌려준다
    }
}
