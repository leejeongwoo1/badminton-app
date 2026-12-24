package io.github.leejeongwoo1.badminton.checkin;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CheckInScheduler {

    private final CheckInService checkInService;
    private final Clock clock;

    /** 1분마다: 오래 활동이 없는 체크인 정리 */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void checkOutInactive() {
        Instant now = clock.instant();
        int count = checkInService.checkOutInactive(now);
        // 대기 중·코트 대기 중은 대기열 취소·게임 해체가 함께 필요해서 한 명씩 (각자 별도 트랜잭션)
        for (Long userId : checkInService.findInactiveQueuedUserIds(now)) {
            try {
                checkInService.autoCheckOut(userId);
                count++;
            } catch (BusinessException e) {
                log.debug("자동 체크아웃 건너뜀 userId={}: {}", userId, e.getErrorCode());
            }
        }
        if (count > 0) {
            log.info("자동 체크아웃 {}명", count);
        }
    }
}
