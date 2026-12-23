package io.github.leejeongwoo1.badminton.gym;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gym_managers")
@IdClass(GymManagerId.class)       // 이 엔티티의 주키는 GymManagerId 상자로 묶는다
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GymManager {

    @Id                             // 주키 1
    private Long userId;

    @Id                             // 주키 2
    private Long gymId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** 체육관을 등록한 사람을 관리자로 만든다 */
    public static GymManager create(Long userId, Long gymId) {
        GymManager manager = new GymManager();
        manager.userId = userId;
        manager.gymId = gymId;
        manager.createdAt = Instant.now();
        return manager;
    }
}