package io.github.leejeongwoo1.badminton.checkin;

import java.time.Clock;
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
        int count = checkInService.checkOutInactive(clock.instant());
        if (count > 0) {
            log.info("자동 체크아웃 {}명", count);
        }
    }
}
