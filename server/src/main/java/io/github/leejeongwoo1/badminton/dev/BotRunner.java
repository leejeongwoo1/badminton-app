package io.github.leejeongwoo1.badminton.dev;

import io.github.leejeongwoo1.badminton.matching.TeamService;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameResultService;
import io.github.leejeongwoo1.badminton.game.GameResult;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.BotAccounts;
import io.github.leejeongwoo1.badminton.user.Gender;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 봇의 "손": 10초마다
 * 0) 팀이 정해진 뒤 {@code bot.confirm-delay}(기본 5초)가 지난 게임에서 아직 확인 안 한 봇이 "확인했어요"
 * 1) 시작 후 {@code bot.result-delay}(기본 2분)가 지난 게임에서 아직 안 고른 봇이 승패를 고르고(처음 고르면 게임 끝)
 * 2) 휴식 중인 봇을 다시 매칭 대기열에 넣는다.
 * 실제 사용자와 똑같이 GameResultService·QueueService를 거치므로 규칙(잠금·조건부 UPDATE·푸시)이 그대로 적용된다.
 */
@Slf4j
@Profile("local")
@Component
public class BotRunner {

    private final GameResultService gameResultService;
    private final TeamService teamService;
    private final QueueService queueService;
    private final BotRegistry registry;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration resultDelay;
    private final Duration confirmDelay;

    BotRunner(GameResultService gameResultService, TeamService teamService, QueueService queueService,
              BotRegistry registry, JdbcClient jdbc, Clock clock,
              @Value("${bot.result-delay:2m}") Duration resultDelay,
              @Value("${bot.confirm-delay:5s}") Duration confirmDelay) {
        this.gameResultService = gameResultService;
        this.teamService = teamService;
        this.confirmDelay = confirmDelay;
        this.queueService = queueService;
        this.registry = registry;
        this.jdbc = jdbc;
        this.clock = clock;
        this.resultDelay = resultDelay;
    }

    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    public void run() {
        confirmTeams(clock.instant());
        reportResults(clock.instant());
        requeueResting();
    }

    /** 팀 확인: 봇은 항상 확인한다 (빠지기 시험은 실제 사용자로) */
    void confirmTeams(Instant now) {
        List<Long[]> pending = jdbc.sql("""
                        select gp.game_id, gp.user_id
                        from game_players gp
                        join games g on g.id = gp.game_id
                        join users u on u.id = gp.user_id
                        where u.email like :bot
                          and g.status = 'CONFIRMING'
                          and g.matched_at <= :cutoff
                          and gp.team_confirmed_at is null
                        order by gp.game_id, gp.user_id
                        """)
                .param("bot", BotAccounts.EMAIL_LIKE)
                .param("cutoff", Timestamp.from(now.minus(confirmDelay)))
                .query((rs, i) -> new Long[]{rs.getLong(1), rs.getLong(2)})
                .list();
        for (Long[] bot : pending) {
            try {
                teamService.confirm(bot[1], bot[0]);
                log.info("봇 팀 확인 gameId={} userId={}", bot[0], bot[1]);
            } catch (BusinessException e) {
                log.info("봇 팀 확인 건너뜀 gameId={} userId={} ({})", bot[0], bot[1], e.getErrorCode());
            }
        }
    }

    private record PendingBot(Long gameId, Long userId, Gender gender, Team team) {
    }

    /** 승패를 고를 때가 된 봇들이 고른다. 같은 게임 안에서는 순서대로 고르므로 AGREE 봇은 앞 사람 결과를 본다 */
    void reportResults(Instant now) {
        List<PendingBot> pending = jdbc.sql("""
                        select gp.game_id, gp.user_id, u.gender, gp.team
                        from game_players gp
                        join games g on g.id = gp.game_id
                        join users u on u.id = gp.user_id
                        where u.email like :bot
                          and g.status in ('IN_PROGRESS', 'ENDED')
                          and g.started_at <= :cutoff
                          and gp.reported_result is null
                        order by gp.game_id, gp.user_id
                        """)
                .param("bot", BotAccounts.EMAIL_LIKE)
                .param("cutoff", Timestamp.from(now.minus(resultDelay)))
                .query((rs, i) -> new PendingBot(rs.getLong(1), rs.getLong(2), Gender.valueOf(rs.getString(3)),
                        Team.valueOf(rs.getString(4))))
                .list();

        for (PendingBot bot : pending) {
            BotResultMode mode = registry.get(bot.userId(), bot.gender()).resultMode();
            if (mode == BotResultMode.NONE) {
                continue;
            }
            GameResult result = mode == BotResultMode.AGREE
                    ? reportedWinner(bot.gameId()).map(w -> w == bot.team() ? GameResult.WIN : GameResult.LOSS)
                            .orElseGet(BotRunner::randomResult)
                    : randomResult();
            try {
                gameResultService.report(bot.userId(), bot.gameId(), new ResultRequest(result));
                log.info("봇 승패 gameId={} userId={} {}", bot.gameId(), bot.userId(), result);
            } catch (BusinessException e) {
                log.info("봇 승패 건너뜀 gameId={} userId={} ({})", bot.gameId(), bot.userId(), e.getErrorCode());
            }
        }
    }

    private record RestingBot(Long userId, Gender gender) {
    }

    /** 휴식 중인(게임을 마친) 봇을 고른 모드로 다시 대기열에 넣는다 */
    void requeueResting() {
        List<RestingBot> resting = jdbc.sql("""
                        select c.user_id, u.gender
                        from check_ins c join users u on u.id = c.user_id
                        where u.email like :bot and c.status = 'RESTING' and c.checked_out_at is null
                        order by c.id
                        """)
                .param("bot", BotAccounts.EMAIL_LIKE)
                .query((rs, i) -> new RestingBot(rs.getLong(1), Gender.valueOf(rs.getString(2))))
                .list();

        for (RestingBot bot : resting) {
            List<GameMode> modes = List.copyOf(registry.get(bot.userId(), bot.gender()).modes());
            try {
                queueService.enqueue(bot.userId(), new QueueRequest(modes));
            } catch (BusinessException e) {
                log.info("봇 재대기 건너뜀 userId={} ({})", bot.userId(), e.getErrorCode());
            }
        }
    }

    /** 먼저 고른 사람의 결과를 이긴 팀으로 바꾼 것 */
    private Optional<Team> reportedWinner(Long gameId) {
        return jdbc.sql("""
                        select team, reported_result from game_players
                        where game_id = :gameId and reported_result is not null order by reported_at, user_id limit 1
                        """)
                .param("gameId", gameId)
                .query((rs, i) -> GameResult.valueOf(rs.getString(2)).winnerFor(Team.valueOf(rs.getString(1))))
                .optional();
    }

    static GameResult randomResult() {
        return ThreadLocalRandom.current().nextBoolean() ? GameResult.WIN : GameResult.LOSS;
    }
}
