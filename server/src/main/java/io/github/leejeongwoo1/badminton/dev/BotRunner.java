package io.github.leejeongwoo1.badminton.dev;

import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameResultService;
import io.github.leejeongwoo1.badminton.game.dto.ScoreRequest;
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
 * 1) 시작 후 {@code bot.score-delay}(기본 2분)가 지난 게임에서 아직 안 낸 봇이 점수를 내고
 * 2) 휴식 중인 봇을 다시 매칭 대기열에 넣는다.
 * 실제 사용자와 똑같이 GameResultService·QueueService를 거치므로 규칙(잠금·조건부 UPDATE·푸시)이 그대로 적용된다.
 */
@Slf4j
@Profile("local")
@Component
public class BotRunner {

    private final GameResultService gameResultService;
    private final QueueService queueService;
    private final BotRegistry registry;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration scoreDelay;

    BotRunner(GameResultService gameResultService, QueueService queueService, BotRegistry registry, JdbcClient jdbc,
              Clock clock, @Value("${bot.score-delay:2m}") Duration scoreDelay) {
        this.gameResultService = gameResultService;
        this.queueService = queueService;
        this.registry = registry;
        this.jdbc = jdbc;
        this.clock = clock;
        this.scoreDelay = scoreDelay;
    }

    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    public void run() {
        submitScores(clock.instant());
        requeueResting();
    }

    private record PendingBot(Long gameId, Long userId, Gender gender) {
    }

    /** 점수 낼 때가 된 봇들이 점수를 낸다. 같은 게임 안에서는 순서대로 내므로 AGREE 봇은 앞 사람 점수를 본다 */
    void submitScores(Instant now) {
        List<PendingBot> pending = jdbc.sql("""
                        select gp.game_id, gp.user_id, u.gender
                        from game_players gp
                        join games g on g.id = gp.game_id
                        join users u on u.id = gp.user_id
                        where u.email like :bot
                          and g.status in ('IN_PROGRESS', 'COLLECTING_SCORES')
                          and g.started_at <= :cutoff
                          and not exists (select 1 from score_submissions s
                                          where s.game_id = gp.game_id and s.user_id = gp.user_id)
                        order by gp.game_id, gp.user_id
                        """)
                .param("bot", BotAccounts.EMAIL_LIKE)
                .param("cutoff", Timestamp.from(now.minus(scoreDelay)))
                .query((rs, i) -> new PendingBot(rs.getLong(1), rs.getLong(2), Gender.valueOf(rs.getString(3))))
                .list();

        for (PendingBot bot : pending) {
            BotScoreMode mode = registry.get(bot.userId(), bot.gender()).scoreMode();
            if (mode == BotScoreMode.NONE) {
                continue;
            }
            ScoreRequest score = mode == BotScoreMode.AGREE
                    ? firstSubmission(bot.gameId()).orElseGet(BotRunner::randomScore)
                    : randomScore();
            try {
                gameResultService.submit(bot.userId(), bot.gameId(), score);
                log.info("봇 점수 제출 gameId={} userId={} {}:{}", bot.gameId(), bot.userId(),
                        score.teamAScore(), score.teamBScore());
            } catch (BusinessException e) {
                log.info("봇 점수 제출 건너뜀 gameId={} userId={} ({})", bot.gameId(), bot.userId(), e.getErrorCode());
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

    private Optional<ScoreRequest> firstSubmission(Long gameId) {
        return jdbc.sql("""
                        select team_a_score, team_b_score from score_submissions
                        where game_id = :gameId order by submitted_at, id limit 1
                        """)
                .param("gameId", gameId)
                .query((rs, i) -> new ScoreRequest(rs.getInt(1), rs.getInt(2)))
                .optional();
    }

    /** 21점제 유효 점수 중 무작위 (이긴 쪽 21, 진 쪽 0~19) */
    static ScoreRequest randomScore() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int loser = random.nextInt(20);
        return random.nextBoolean() ? new ScoreRequest(21, loser) : new ScoreRequest(loser, 21);
    }
}
