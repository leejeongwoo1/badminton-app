package io.github.leejeongwoo1.badminton.user;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.auth.RefreshTokenRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GameResult;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameResultService;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.gym.GymManager;
import io.github.leejeongwoo1.badminton.gym.GymManagerRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.push.PushTokenService;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/** 회원 탈퇴(#39): 앱 API(DELETE /users/me)와 웹 페이지(/account/delete) */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class AccountDeletionApiTest {

    static final String PASSWORD = "password123";

    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired MatchingTestFixture fixture;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired RefreshTokenRepository refreshTokenRepository;
    @Autowired PushTokenService pushTokenService;
    @Autowired GymManagerRepository gymManagerRepository;
    @Autowired CheckInService checkInService;
    @Autowired QueueService queueService;
    @Autowired MatchingService matchingService;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired GameRepository gameRepository;
    @Autowired GameResultService gameResultService;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired EntityManager entityManager;

    static int nextIp = 1;

    /** 횟수 제한이 테스트끼리 섞이지 않게 요청마다 다른 IP */
    static RequestPostProcessor newIp() {
        int n = nextIp++;
        return request -> {
            request.setRemoteAddr("192.0.2." + (n % 250 + 1));
            return request;
        };
    }

    record Account(Long id, String email, String nickname) {
    }

    Account account() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.create("del-" + suffix + "@test.com", passwordEncoder.encode(PASSWORD),
                "탈퇴" + suffix, Gender.MALE, Grade.C, 1995));
        return new Account(user.getId(), user.getEmail(), user.getNickname());
    }

    String bearer(Long userId) {
        return "Bearer " + accessTokenIssuer.issue(userId);
    }

    org.springframework.test.web.servlet.ResultActions deleteMe(Long userId, String password) throws Exception {
        return mockMvc.perform(delete("/api/v1/users/me").header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}"));
    }

    User reload(Long id) {
        entityManager.clear();
        return userRepository.findById(id).orElseThrow();
    }

    // ---------------- 앱: DELETE /users/me ----------------

    @Test
    void 탈퇴하면_개인_정보가_지워지고_토큰_푸시_관리자_권한이_없어진다() throws Exception {
        Account me = account();
        mockMvc.perform(post("/api/v1/auth/login").with(newIp()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + me.email() + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
        pushTokenService.register(me.id(), "push-" + me.id());
        Long gymId = fixture.gym(1);
        gymManagerRepository.save(GymManager.create(me.id(), gymId));
        String oldToken = bearer(me.id());

        deleteMe(me.id(), PASSWORD).andExpect(status().isNoContent());

        User deleted = reload(me.id());
        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.getEmail()).isNull();
        assertThat(deleted.getNickname()).isNull();
        assertThat(deleted.getPasswordHash()).isNull();
        assertThat(deleted.getBirthYear()).isNull();
        assertThat(deleted.getDisplayNickname()).isEqualTo("탈퇴한 사용자");
        assertThat(jdbcTemplate.queryForObject("select count(*) from refresh_tokens where user_id = ?", Long.class, me.id())).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from push_tokens where user_id = ?", Long.class, me.id())).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from gym_managers where user_id = ?", Long.class, me.id())).isZero();
        // 체육관은 남는다
        assertThat(jdbcTemplate.queryForObject("select count(*) from gyms where id = ?", Long.class, gymId)).isOne();

        // 이미 받은 access 토큰은 바로 401
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", oldToken)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/me/current").header("Authorization", oldToken)).andExpect(status().isUnauthorized());
        // 예전 이메일로는 로그인 불가
        mockMvc.perform(post("/api/v1/auth/login").with(newIp()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + me.email() + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 탈퇴한_뒤_같은_이메일과_닉네임으로_다시_가입할_수_있다() throws Exception {
        Account me = account();
        deleteMe(me.id(), PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/signup").with(newIp()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + me.email() + "\",\"password\":\"" + PASSWORD + "\",\"nickname\":\""
                                + me.nickname() + "\",\"gender\":\"FEMALE\",\"grade\":\"B\",\"birthYear\":1990}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mmr").value(1400));   // 완전히 새 계정
    }

    @Test
    void 비밀번호가_틀리면_400이고_아무것도_바뀌지_않는다() throws Exception {
        Account me = account();
        deleteMe(me.id(), "wrong-password")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        assertThat(reload(me.id()).isDeleted()).isFalse();
    }

    @Test
    void 비밀번호를_10번_틀리면_잠시_막힌다() throws Exception {
        Account me = account();
        for (int i = 0; i < 10; i++) {
            deleteMe(me.id(), "wrong-" + i).andExpect(status().isBadRequest());
        }
        deleteMe(me.id(), PASSWORD).andExpect(status().isTooManyRequests());
        assertThat(reload(me.id()).isDeleted()).isFalse();
    }

    @Test
    void 비밀번호가_비어_있으면_400() throws Exception {
        Account me = account();
        deleteMe(me.id(), "").andExpect(status().isBadRequest());
    }

    @Test
    void 체크인_중이면_409이고_체크아웃하면_탈퇴할_수_있다() throws Exception {
        Account me = account();
        Long gymId = fixture.gym(1);
        checkInService.checkIn(me.id(), gymId, MatchingTestFixture.AT_GYM);

        deleteMe(me.id(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHECKED_IN_CANNOT_DELETE"))
                .andExpect(jsonPath("$.message").value("체크아웃한 뒤에 탈퇴할 수 있어요."));
        assertThat(reload(me.id()).isDeleted()).isFalse();

        checkInService.checkOut(me.id());
        deleteMe(me.id(), PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void 탈퇴해도_게임_기록은_남고_다른_참가자에게는_탈퇴한_사용자로_보인다() throws Exception {
        Long gymId = fixture.gym(1);
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Long id = account().id();
            checkInService.checkIn(id, gymId, MatchingTestFixture.AT_GYM);
            queueService.enqueue(id, new QueueRequest(List.of(ANY)));
            users.add(id);
        }
        fixture.matchAndConfirm(gymId);
        Long checkInId = checkInService.getCurrent(users.get(0)).checkInId();
        Long gameId = queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, QueueEntryStatus.MATCHED)
                .orElseThrow().getGameId();
        for (GamePlayer p : gamePlayerRepository.findByGameId(gameId)) {   // 모두 "A팀 승"으로
            gameResultService.report(p.getUserId(), gameId,
                    new ResultRequest(p.getTeam() == Team.A ? GameResult.WIN : GameResult.LOSS));
        }
        assertThat(gameRepository.findById(gameId).orElseThrow().getStatus()).isEqualTo(GameStatus.CONFIRMED);

        Long leaver = users.get(0);
        checkInService.checkOut(leaver);
        deleteMe(leaver, PASSWORD).andExpect(status().isNoContent());

        // 게임 기록·MMR 기록은 그대로
        List<GamePlayer> players = gamePlayerRepository.findByGameId(gameId);
        assertThat(players).hasSize(4);
        assertThat(players).filteredOn(p -> p.getUserId().equals(leaver)).singleElement()
                .satisfies(p -> assertThat(p.getMmrAfter()).isNotNull());
        // 다른 참가자가 게임을 보면 "탈퇴한 사용자"
        mockMvc.perform(get("/api/v1/games/{id}", gameId).header("Authorization", bearer(users.get(1))))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("탈퇴한 사용자")));
        assertThat(reload(users.get(1)).getDisplayNickname()).isNotEqualTo("탈퇴한 사용자");
    }

    @Test
    void DB_제약_탈퇴했는데_개인_정보가_남을_수_없다() {
        Account me = account();
        assertThatThrownBy(() -> jdbcTemplate.update("update users set deleted_at = now() where id = ?", me.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void DB_제약_탈퇴하지_않았는데_개인_정보를_비울_수_없다() {
        Account me = account();
        assertThatThrownBy(() -> jdbcTemplate.update("update users set email = null where id = ?", me.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------- 웹: /account/delete ----------------

    @Test
    void 웹_페이지는_토큰_없이_열리고_HTML_폼을_보여_준다() throws Exception {
        mockMvc.perform(get("/account/delete"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("frame-ancestors 'none'")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<form method=\"post\" action=\"/account/delete\">")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("탈퇴한 사용자")));
    }

    @Test
    void 웹에서_이메일과_비밀번호로_탈퇴() throws Exception {
        Account me = account();
        mockMvc.perform(post("/account/delete").with(newIp()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", me.email()).param("password", PASSWORD).param("confirm", "yes"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("계정을 삭제했어요")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("<form"))));
        assertThat(reload(me.id()).isDeleted()).isTrue();
    }

    @Test
    void 웹에서_비밀번호가_틀리면_401_안내와_폼을_다시_보여_준다() throws Exception {
        Account me = account();
        mockMvc.perform(post("/account/delete").with(newIp()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", me.email()).param("password", "wrong").param("confirm", "yes"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("이메일 또는 비밀번호가 맞지 않아요.")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<form")));
        assertThat(reload(me.id()).isDeleted()).isFalse();
    }

    @Test
    void 웹에서_확인란에_체크하지_않으면_400() throws Exception {
        Account me = account();
        mockMvc.perform(post("/account/delete").with(newIp()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", me.email()).param("password", PASSWORD))
                .andExpect(status().isBadRequest());
        assertThat(reload(me.id()).isDeleted()).isFalse();
    }

    @Test
    void 웹에서도_체크인_중이면_409() throws Exception {
        Account me = account();
        checkInService.checkIn(me.id(), fixture.gym(1), MatchingTestFixture.AT_GYM);
        mockMvc.perform(post("/account/delete").with(newIp()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", me.email()).param("password", PASSWORD).param("confirm", "yes"))
                .andExpect(status().isConflict())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("체크아웃한 뒤에 탈퇴할 수 있어요.")));
    }

    @Test
    void 웹_페이지는_입력값을_화면에_다시_찍지_않는다() throws Exception {
        mockMvc.perform(post("/account/delete").with(newIp()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "<script>alert(1)</script>@x.com").param("password", "x").param("confirm", "yes"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("<script>"))));
    }
}
