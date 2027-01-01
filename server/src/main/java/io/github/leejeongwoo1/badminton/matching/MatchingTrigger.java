package io.github.leejeongwoo1.badminton.matching;

import java.time.Clock;
import java.time.Instant;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 매칭을 언제 돌리는가.
 * 1. 이벤트: 대기열 진입·게임 해체가 커밋된 직후, 그 체육관만 비동기로 (요청한 사용자는 기다리지 않음)
 * 2. 스케줄러: 15초마다 대기자가 있는 모든 체육관 (기다릴수록 MMR 허용 범위가 넓어지므로 주기적으로 다시 봐야 함)
 * 팀 확인 시간(3분)이 지난 게임은 5초마다 찾아 해산한다 (게임마다 별도 트랜잭션).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MatchingTrigger {

    private final MatchingService matchingService;
    private final TeamService teamService;
    private final Clock clock;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMatchingRequested(MatchingRequestedEvent event) {
        runSafely(event.gymId());
    }

    @Scheduled(fixedDelay = 15_000, initialDelay = 15_000)
    public void retryAll() {
        matchingService.gymsToProcess().forEach(this::runSafely);
    }

    @Scheduled(fixedDelay = 5_000, initialDelay = 5_000)
    public void expireConfirmations() {
        Instant now = clock.instant();
        for (Long gameId : teamService.findExpired(now)) {
            try {
                teamService.expire(gameId, now);
            } catch (RuntimeException e) {
                log.error("팀 확인 시간 초과 처리 실패 gameId={}", gameId, e);
            }
        }
    }

    private void runSafely(Long gymId) {
        try {
            matchingService.run(gymId);
        } catch (RuntimeException e) {
            log.error("매칭 실패 gymId={}", gymId, e);
        }
    }
}
