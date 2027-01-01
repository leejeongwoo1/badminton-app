package io.github.leejeongwoo1.badminton.dev;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.dev.dto.BotCreateRequest;
import io.github.leejeongwoo1.badminton.dev.dto.BotRemoveResponse;
import io.github.leejeongwoo1.badminton.dev.dto.BotResponse;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameResultService;
import io.github.leejeongwoo1.badminton.game.GameResult;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** local 프로필에서 봇이 체크인·대기·승패 고르기·재대기를 하는지 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
@Import(MatchingTestFixture.class)
class BotTest {

    /** application-local.properties의 bot.score-delay(2m)보다 늦은 시각 */
    static final Duration AFTER_DELAY = Duration.ofMinutes(3);

    @Autowired BotService botService;
    @Autowired BotRunner botRunner;
    @Autowired MatchingService matchingService;
    @Autowired QueueService queueService;
    @Autowired GameResultService gameResultService;
    @Autowired MatchingTestFixture fixture;
    @Autowired JdbcClient jdbc;
    @Autowired Clock clock;
    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;

    Long gymId;

    @BeforeEach
    void setUp() {
        gymId = fixture.gym(1);
    }

    List<BotResponse> bots(int count, BotResultMode resultMode) {
        return botService.create(gymId,
                new BotCreateRequest(count, Gender.MALE, Grade.C, List.of(GameMode.ANY), resultMode)).bots();
    }

    String checkInStatus(Long userId) {
        return jdbc.sql("select status from check_ins where user_id = :u and checked_out_at is null")
                .param("u", userId).query(String.class).single();
    }

    Long gameOf(Long userId) {
        return jdbc.sql("select game_id from game_players where user_id = :u").param("u", userId)
                .query(Long.class).single();
    }

    String gameStatus(Long gameId) {
        return jdbc.sql("select status from games where id = :g").param("g", gameId).query(String.class).single();
    }

    /** 고른 승패를 "이긴 팀"으로 바꾼 것 (고른 사람만) */
    List<Team> reportedWinners(Long gameId) {
        return jdbc.sql("select team, reported_result from game_players where game_id = :g and reported_result is not null")
                .param("g", gameId)
                .query((rs, i) -> GameResult.valueOf(rs.getString(2)).winnerFor(Team.valueOf(rs.getString(1)))).list();
    }

    Instant afterDelay() {
        return clock.instant().plus(AFTER_DELAY);
    }

    @Test
    void 봇을_만들면_봇_이메일로_가입하고_체크인해서_매칭_대기한다() {
        List<BotResponse> bots = bots(3, null);

        assertThat(bots).hasSize(3).allSatisfy(bot -> {
            assertThat(bot.resultMode()).isEqualTo(BotResultMode.AGREE);
            assertThat(bot.mmr()).isEqualTo(1200);
            assertThat(checkInStatus(bot.userId())).isEqualTo("QUEUED");
            String email = jdbc.sql("select email from users where id = :u").param("u", bot.userId())
                    .query(String.class).single();
            assertThat(email).startsWith("bot-").endsWith("@bot.local");
            Long gym = jdbc.sql("select gym_id from check_ins where user_id = :u").param("u", bot.userId())
                    .query(Long.class).single();
            assertThat(gym).isEqualTo(gymId);
        });
    }

    @Test
    void 옵션을_생략하면_성별에_맞는_모드를_전부_고르고_모드로_성별을_정한다() {
        List<BotResponse> any = botService.create(gymId, new BotCreateRequest(4, null, null, null, null)).bots();
        assertThat(any).allSatisfy(bot -> assertThat(bot.modes())
                .contains(GameMode.MIXED_DOUBLES, GameMode.ANY)
                .doesNotContain(bot.gender() == Gender.MALE ? GameMode.WOMEN_DOUBLES : GameMode.MEN_DOUBLES));

        List<BotResponse> women = botService.create(gymId,
                new BotCreateRequest(3, null, null, List.of(GameMode.WOMEN_DOUBLES), null)).bots();
        assertThat(women).extracting(BotResponse::gender).containsOnly(Gender.FEMALE);
    }

    @Test
    void 잘못된_요청은_거부() {
        assertError(() -> botService.create(gymId,
                new BotCreateRequest(1, Gender.FEMALE, null, List.of(GameMode.MEN_DOUBLES), null)),
                ErrorCode.INVALID_MODE_FOR_GENDER);
        assertError(() -> botService.create(gymId,
                new BotCreateRequest(1, null, null, List.of(GameMode.MEN_DOUBLES, GameMode.WOMEN_DOUBLES), null)),
                ErrorCode.INVALID_MODE_FOR_GENDER);
        assertError(() -> botService.create(gymId, new BotCreateRequest(1, null, null, List.of(), null)),
                ErrorCode.EMPTY_MODES);
        assertError(() -> botService.create(999_999_999L, new BotCreateRequest(1, null, null, null, null)),
                ErrorCode.GYM_NOT_FOUND);
    }

    @Test
    void AGREE_봇_네_명은_지연_뒤_같은_승패를_골라_확정되고_다시_대기열로_간다() {
        List<BotResponse> bots = bots(4, BotResultMode.AGREE);
        matchingService.run(gymId);   // 실제로는 커밋 후 MatchingRequestedEvent로 실행
        Long gameId = gameOf(bots.getFirst().userId());
        assertThat(gameStatus(gameId)).isEqualTo("CONFIRMING");

        botRunner.confirmTeams(clock.instant());   // 아직 확인 지연 전
        assertThat(gameStatus(gameId)).isEqualTo("CONFIRMING");
        botRunner.confirmTeams(clock.instant().plusSeconds(10));   // 4명 확인 → 빈 코트로 바로 시작
        assertThat(gameStatus(gameId)).isEqualTo("IN_PROGRESS");

        botRunner.reportResults(clock.instant());   // 아직 지연 전
        assertThat(reportedWinners(gameId)).isEmpty();

        botRunner.reportResults(afterDelay());
        List<Team> winners = reportedWinners(gameId);
        assertThat(winners).hasSize(4).containsOnly(winners.getFirst());
        assertThat(gameStatus(gameId)).isEqualTo("CONFIRMED");

        assertThat(bots).allSatisfy(bot -> assertThat(checkInStatus(bot.userId())).isEqualTo("RESTING"));
        botRunner.requeueResting();
        assertThat(bots).allSatisfy(bot -> assertThat(checkInStatus(bot.userId())).isEqualTo("QUEUED"));
    }

    @Test
    void AGREE_봇은_사람이_먼저_고른_결과를_따라간다() {
        Long human = fixture.checkedIn(gymId, Gender.FEMALE, Grade.C);
        queueService.enqueue(human, new QueueRequest(List.of(GameMode.ANY)));
        bots(3, BotResultMode.AGREE);
        fixture.matchAndConfirm(gymId);
        Long gameId = gameOf(human);
        Team humanTeam = jdbc.sql("select team from game_players where game_id = :g and user_id = :u")
                .param("g", gameId).param("u", human).query((rs, i) -> Team.valueOf(rs.getString(1))).single();

        gameResultService.report(human, gameId, new ResultRequest(GameResult.LOSS));
        botRunner.reportResults(afterDelay());

        assertThat(reportedWinners(gameId)).hasSize(4).containsOnly(humanTeam.opponent());
        assertThat(gameStatus(gameId)).isEqualTo("CONFIRMED");
    }

    @Test
    void RANDOM_봇은_각자_무작위로_고른다() {
        List<BotResponse> bots = bots(4, BotResultMode.RANDOM);
        fixture.matchAndConfirm(gymId);
        Long gameId = gameOf(bots.getFirst().userId());

        botRunner.reportResults(afterDelay());

        assertThat(reportedWinners(gameId)).hasSize(4);
        assertThat(gameStatus(gameId)).isIn("CONFIRMED", "VOIDED");   // 우연히 모두 맞으면 확정
    }

    @Test
    void NONE_봇은_고르지_않는다() {
        List<BotResponse> bots = bots(4, BotResultMode.NONE);
        fixture.matchAndConfirm(gymId);
        Long gameId = gameOf(bots.getFirst().userId());

        botRunner.reportResults(afterDelay());

        assertThat(reportedWinners(gameId)).isEmpty();
        assertThat(gameStatus(gameId)).isEqualTo("IN_PROGRESS");
    }

    @Test
    void 봇_내보내기는_대기_중인_봇만_체크아웃하고_게임_중인_봇은_건너뛴다() {
        List<BotResponse> playing = bots(4, BotResultMode.NONE);
        fixture.matchAndConfirm(gymId);           // 코트 1개 → 4명 게임 중
        List<BotResponse> waiting = bots(2, BotResultMode.NONE);

        BotRemoveResponse result = botService.removeAll(gymId);

        assertThat(result).isEqualTo(new BotRemoveResponse(2, 4));
        assertThat(waiting).allSatisfy(bot -> assertThat(jdbc.sql(
                        "select count(*) from check_ins where user_id = :u and checked_out_at is null")
                .param("u", bot.userId()).query(Long.class).single()).isZero());
        assertThat(playing).allSatisfy(bot -> assertThat(checkInStatus(bot.userId())).isEqualTo("PLAYING"));
    }

    @Test
    void API로_봇을_만들고_내보낸다() throws Exception {
        String token = "Bearer " + accessTokenIssuer.issue(fixture.user(Gender.MALE, Grade.C));

        mockMvc.perform(post("/api/v1/dev/gyms/{gymId}/bots", gymId).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"count\": 2, \"gender\": \"FEMALE\", \"resultMode\": \"RANDOM\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bots.length()").value(2))
                .andExpect(jsonPath("$.bots[0].gender").value("FEMALE"))
                .andExpect(jsonPath("$.bots[0].resultMode").value("RANDOM"));

        for (String body : List.of("{\"count\": 0}", "{\"count\": 21}", "{}")) {
            mockMvc.perform(post("/api/v1/dev/gyms/{gymId}/bots", gymId).header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/dev/gyms/{gymId}/bots", gymId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"count\": 1}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/v1/dev/gyms/{gymId}/bots", gymId).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedOut").value(2))
                .andExpect(jsonPath("$.skipped").value(0));
    }

    static void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(code);
    }
}
