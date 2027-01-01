package io.github.leejeongwoo1.badminton.global;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import java.util.Base64;
import java.nio.charset.StandardCharsets;

/**
 * 보안 점검: 토큰 없이·위조 토큰으로는 체육관 조회(둘러보기) 말고는 아무것도 못 하고, 게임은 참가자만 조회·조작할 수 있다.
 * (그 외 API는 경로에 남의 ID를 받지 않고 토큰의 사용자 = 본인 것만 다룬다)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class AuthorizationApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired MatchingTestFixture fixture;
    @Autowired QueueService queueService;
    @Autowired MatchingService matchingService;
    @Autowired CheckInService checkInService;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired GamePlayerRepository gamePlayerRepository;

    /** 토큰 없이 되는 API: 로그인 전 둘러보기용 체육관 조회만 (나머지는 아래 protectedApis) */
    @Test
    void 체육관_조회는_토큰_없이_된다() throws Exception {
        Long gymId = fixture.gym(2);
        mockMvc.perform(get("/api/v1/gyms").param("lat", "37.5").param("lng", "127.0")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/gyms").param("query", "체육관")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/gyms/{id}", gymId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gymId").value(gymId));
        mockMvc.perform(get("/api/v1/gyms/{id}/status", gymId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courts.length()").value(2));
    }

    @Test
    void 체육관_등록과_체크인은_토큰_없이_안_된다() throws Exception {
        Long gymId = fixture.gym(1);
        mockMvc.perform(post("/api/v1/gyms").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/gyms/{id}/check-ins", gymId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":37.5,\"longitude\":127.0}"))
                .andExpect(status().isUnauthorized());
    }

    /** 토큰이 필요한 모든 API */
    static Stream<Arguments> protectedApis() {
        return Stream.of(
                Arguments.of("POST /auth/logout", post("/api/v1/auth/logout")),
                Arguments.of("GET /users/me", get("/api/v1/users/me")),
                Arguments.of("DELETE /users/me", delete("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"x\"}")),
                Arguments.of("PUT /users/me/push-token", put("/api/v1/users/me/push-token").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"t\"}")),
                Arguments.of("GET /me/current", get("/api/v1/me/current")),
                Arguments.of("GET /users/me/gyms", get("/api/v1/users/me/gyms")),
                Arguments.of("GET /admin/gyms", get("/api/v1/admin/gyms").param("status", "PENDING")),
                Arguments.of("POST /admin/gyms/{id}/approve", post("/api/v1/admin/gyms/1/approve")),
                Arguments.of("POST /admin/gyms/{id}/reject", post("/api/v1/admin/gyms/1/reject").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")),
                Arguments.of("POST /gyms", post("/api/v1/gyms").contentType(MediaType.APPLICATION_JSON).content("{}")),
                Arguments.of("POST /gyms/{id}/check-ins", post("/api/v1/gyms/1/check-ins").contentType(MediaType.APPLICATION_JSON).content("{}")),
                Arguments.of("GET /check-ins/current", get("/api/v1/check-ins/current")),
                Arguments.of("DELETE /check-ins/current", delete("/api/v1/check-ins/current")),
                Arguments.of("POST /queue", post("/api/v1/queue").contentType(MediaType.APPLICATION_JSON).content("{\"modes\":[\"ANY\"]}")),
                Arguments.of("DELETE /queue/current", delete("/api/v1/queue/current")),
                Arguments.of("GET /games/{id}", get("/api/v1/games/1")),
                Arguments.of("POST /games/{id}/no-shows", post("/api/v1/games/1/no-shows").contentType(MediaType.APPLICATION_JSON).content("{\"userIds\":[1]}")),
                Arguments.of("POST /games/{id}/result", post("/api/v1/games/1/result").contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"WIN\"}")),
                Arguments.of("POST /games/{id}/confirm", post("/api/v1/games/1/confirm")),
                Arguments.of("POST /games/{id}/leave", post("/api/v1/games/1/leave")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("protectedApis")
    void 토큰이_없으면_401(String name, MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("protectedApis")
    void 서명이_틀린_토큰이면_401(String name, MockHttpServletRequestBuilder request) throws Exception {
        String token = accessTokenIssuer.issue(fixture.user(Gender.MALE, Grade.C));
        String forged = token.substring(0, token.length() - 4) + (token.endsWith("AAAA") ? "BBBB" : "AAAA");
        mockMvc.perform(request.header("Authorization", "Bearer " + forged)).andExpect(status().isUnauthorized());
    }

    @Test
    void 서명_없는_토큰_alg_none은_401() throws Exception {
        Long userId = fixture.user(Gender.MALE, Grade.C);
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString(("{\"sub\":\"" + userId + "\",\"exp\":" + (Instant.now().getEpochSecond() + 600) + "}")
                .getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + header + "." + payload + "."))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 없는_사용자의_토큰은_401() throws Exception {
        mockMvc.perform(get("/api/v1/me/current").header("Authorization", "Bearer " + accessTokenIssuer.issue(Long.MAX_VALUE)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 만료된_토큰은_401() throws Exception {
        Long userId = fixture.user(Gender.MALE, Grade.C);
        Instant past = Instant.now().minusSeconds(3600);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(userId)).issuedAt(past.minusSeconds(1800)).expiresAt(past).build();
        String expired = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    // ---------------- 게임: 참가자만 ----------------

    Long gameId;
    List<Long> players;
    String outsider;

    @BeforeEach
    void startGame() {
        Long gymId = fixture.gym(1);
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Long userId = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
            queueService.enqueue(userId, new QueueRequest(List.of(ANY)));
            users.add(userId);
        }
        fixture.matchAndConfirm(gymId);
        Long checkInId = checkInService.getCurrent(users.get(0)).checkInId();
        gameId = queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, QueueEntryStatus.MATCHED)
                .orElseThrow().getGameId();
        players = gamePlayerRepository.findByGameId(gameId).stream().map(GamePlayer::getUserId).toList();
        // 같은 체육관에 체크인했지만 이 게임에는 없는 사람
        outsider = "Bearer " + accessTokenIssuer.issue(fixture.checkedIn(gymId, Gender.MALE, Grade.C));
    }

    @Test
    void 참가자가_아니면_게임_조회_403() throws Exception {
        mockMvc.perform(get("/api/v1/games/{id}", gameId).header("Authorization", outsider))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_PARTICIPANT"));
    }

    @Test
    void 참가자가_아니면_팀_확인_빠지기_403() throws Exception {
        mockMvc.perform(post("/api/v1/games/{id}/confirm", gameId).header("Authorization", outsider))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_PARTICIPANT"));
        mockMvc.perform(post("/api/v1/games/{id}/leave", gameId).header("Authorization", outsider))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_PARTICIPANT"));

        // 참가자: 이미 4명 확인이 끝난 게임은 다시 눌러도 지금 상태, 게임 중에는 빠질 수 없다
        mockMvc.perform(post("/api/v1/games/{id}/confirm", gameId).header("Authorization", bearer(players.get(0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.confirmedCount").value(4));
        mockMvc.perform(post("/api/v1/games/{id}/leave", gameId).header("Authorization", bearer(players.get(0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_GAME_STATUS"));
    }

    @Test
    void 참가자가_아니면_승패_제출_403_게임은_그대로() throws Exception {
        mockMvc.perform(post("/api/v1/games/{id}/result", gameId).header("Authorization", outsider)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"WIN\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_PARTICIPANT"));

        // 참가자는 된다 (게임의 첫 제출 = 게임 끝)
        mockMvc.perform(post("/api/v1/games/{id}/result", gameId).header("Authorization", bearer(players.get(0)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"WIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENDED"));
    }

    @Test
    void 참가자가_아니면_불참_신고_403() throws Exception {
        mockMvc.perform(post("/api/v1/games/{id}/no-shows", gameId).header("Authorization", outsider)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userIds\":[" + players.get(0) + "]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_PARTICIPANT"));
    }

    @Test
    void 참가자는_게임을_조회할_수_있다() throws Exception {
        mockMvc.perform(get("/api/v1/games/{id}", gameId).header("Authorization", bearer(players.get(0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameId").value(gameId));
    }

    String bearer(Long userId) {
        return "Bearer " + accessTokenIssuer.issue(userId);
    }
}
