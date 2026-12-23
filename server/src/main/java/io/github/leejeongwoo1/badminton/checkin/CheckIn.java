package io.github.leejeongwoo1.badminton.checkin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 체육관 방문 1회 = 1행. 사용자의 현재 상태(status)를 가진다.
 * 상태 변경은 엔티티 setter가 아니라 CheckInRepository의 조건부 UPDATE로만 한다 (동시성).
 */
@Entity
@Table(name = "check_ins")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CheckIn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private Long gymId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CheckInStatus status;

    @Column(nullable = false, updatable = false)
    private Instant checkedInAt;

    @Column(nullable = false)
    private Instant lastActiveAt;

    private Instant checkedOutAt;

    public static CheckIn create(Long userId, Long gymId, Instant now) {
        CheckIn checkIn = new CheckIn();
        checkIn.userId = userId;
        checkIn.gymId = gymId;
        checkIn.status = CheckInStatus.RESTING;
        checkIn.checkedInAt = now;
        checkIn.lastActiveAt = now;
        return checkIn;
    }
}
