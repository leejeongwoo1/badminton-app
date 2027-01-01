package io.github.leejeongwoo1.badminton.game;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 30초마다 승패 집계 마감·방치된 게임 무효 처리 (게임마다 별도 트랜잭션) */
@Slf4j
@Component
@RequiredArgsConstructor
public class GameScheduler {

    private final GameRepository gameRepository;
    private final GameResultService gameResultService;
    private final Clock clock;

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void run() {
        Instant now = clock.instant();
        each(gameRepository.findIdsEndedBefore(GameStatus.ENDED, now.minus(gameResultService.collectWindow())),
                id -> gameResultService.closeCollecting(id, now));
        each(gameRepository.findIdsInProgressStartedBefore(now.minus(gameResultService.abandonAfter())),
                id -> gameResultService.voidAbandoned(id, now));
    }

    private static void each(List<Long> gameIds, Consumer<Long> task) {
        for (Long gameId : gameIds) {
            try {
                task.accept(gameId);
            } catch (RuntimeException e) {
                log.error("게임 결과 처리 실패 gameId={}", gameId, e);
            }
        }
    }
}
