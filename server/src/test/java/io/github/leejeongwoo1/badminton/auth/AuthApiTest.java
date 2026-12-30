package io.github.leejeongwoo1.badminton.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 보안 필터까지 포함한 HTTP 수준 확인: 어떤 요청이 토큰 없이 통과하고, 막히면 어떤 응답인지 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired AccessTokenIssuer accessTokenIssuer;

    Long userId;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        userId = userRepository.save(User.create(
                "authapi-" + suffix + "@test.com", "hash", "인증api" + suffix, Gender.FEMALE, Grade.D, 1995)).getId();
    }

    @Test
    void 토큰_없이_보호된_API를_부르면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(get("/api/v1/check-ins/current"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 위조된_토큰이면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(get("/api/v1/check-ins/current").header("Authorization", "Bearer abc.def.ghi"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 올바른_토큰이면_토큰의_사용자로_처리된다() throws Exception {
        // 체크인하지 않은 사용자이므로 404 NOT_CHECKED_IN = 인증은 통과하고 사용자 번호가 전달됨
        mockMvc.perform(get("/api/v1/check-ins/current")
                        .header("Authorization", "Bearer " + accessTokenIssuer.issue(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_CHECKED_IN"));
    }

    @Test
    void 로그인은_토큰_없이_부를_수_있다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody-" + UUID.randomUUID() + "@test.com\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void 로그아웃은_토큰이_필요하다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + accessTokenIssuer.issue(userId)))
                .andExpect(status().isNoContent());
    }
}
