package io.github.leejeongwoo1.badminton.queue;

import io.github.leejeongwoo1.badminton.game.GameMode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * queue_entries: "매칭 시작" 1번 = 1행. 고른 모드들은 queue_entry_modes 테이블에 저장된다.
 * 상태 변경은 QueueEntryRepository의 조건부 UPDATE로만 한다.
 */
@Entity
@Table(name = "queue_entries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QueueEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long checkInId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private QueueEntryStatus status;

    /** 대기 시작 시각 = 대기 순번. 게임이 해체돼 다시 대기로 돌아와도 바뀌지 않는다 */
    @Column(nullable = false, updatable = false)
    private Instant enqueuedAt;

    private Long gameId;
    private Instant leftAt;

    /** 값 목록을 별도 테이블(queue_entry_modes)에 저장하는 JPA 기능 */
    @ElementCollection
    @CollectionTable(name = "queue_entry_modes", joinColumns = @JoinColumn(name = "queue_entry_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false)
    private Set<GameMode> modes = EnumSet.noneOf(GameMode.class);

    public static QueueEntry create(Long checkInId, Set<GameMode> modes, Instant now) {
        QueueEntry entry = new QueueEntry();
        entry.checkInId = checkInId;
        entry.status = QueueEntryStatus.WAITING;
        entry.enqueuedAt = now;
        entry.modes = EnumSet.copyOf(modes);
        return entry;
    }
}
