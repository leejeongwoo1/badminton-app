package io.github.leejeongwoo1.badminton.gym;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "courts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Court {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)        // 코트 여러 개 → 체육관 하나
    @JoinColumn(name = "gym_id", nullable = false)   // DB에서는 gym_id 컬럼으로 연결
    private Gym gym;                          // 이 코트가 속한 체육관

    @Column(nullable = false)
    private int courtNumber;                  // 사람이 부르는 번호 (1번 코트, 2번 코트…)

    @Enumerated(EnumType.STRING)              // DB에 'AVAILABLE'처럼 글자로 저장
    @Column(nullable = false)
    private CourtStatus status;

    /** 체육관 등록할 때 코트를 만든다. 처음에는 비어 있는 상태 */
    public static Court create(Gym gym, int courtNumber) {
        Court court = new Court();
        court.gym = gym;
        court.courtNumber = courtNumber;
        court.status = CourtStatus.AVAILABLE;
        return court;
    }
}