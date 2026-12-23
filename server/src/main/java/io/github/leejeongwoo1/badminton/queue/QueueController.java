package io.github.leejeongwoo1.badminton.queue;

import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import io.github.leejeongwoo1.badminton.queue.dto.QueueEntryResponse;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/queue")
@RequiredArgsConstructor
public class QueueController {

    private final QueueService queueService;

    /** POST /api/v1/queue : 매칭 시작 */
    @PostMapping
    public ResponseEntity<QueueEntryResponse> enqueue(@CurrentUserId Long userId, @RequestBody QueueRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(queueService.enqueue(userId, request));
    }

    /** DELETE /api/v1/queue/current : 매칭 취소 */
    @DeleteMapping("/current")
    public ResponseEntity<Void> cancel(@CurrentUserId Long userId) {
        queueService.cancel(userId);
        return ResponseEntity.noContent().build();
    }
}
