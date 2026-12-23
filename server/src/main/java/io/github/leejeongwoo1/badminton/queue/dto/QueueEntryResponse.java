package io.github.leejeongwoo1.badminton.queue.dto;

import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import java.time.Instant;

public record QueueEntryResponse(Long queueEntryId, QueueEntryStatus status, Instant enqueuedAt) {

    public static QueueEntryResponse from(QueueEntry entry) {
        return new QueueEntryResponse(entry.getId(), entry.getStatus(), entry.getEnqueuedAt());
    }
}
