package io.github.leejeongwoo1.badminton.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.global.security.JwtProperties;
import io.github.leejeongwoo1.badminton.global.security.ProductionSecretCheck;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인·회원가입 횟수 제한. 테스트끼리 서로 영향을 주지 않게 요청마다 다른 IP(remoteAddr)를 쓴다.
 * (로컬·테스트는 프록시가 없어서 헤더가 아닌 접속 주소로 구분한다 — Fly-Client-IP는 운영 프로필에서만)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthRateLimitApiTest {

    static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    @Autowired MockMvc mockMvc;
    @Autowired JwtProperties jwtProperties;

    static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    static String newIp() {
        int n = NEXT_IP.getAndIncrement();
        return "198.51." + (n / 250) + "." + (n % 250 + 1);
    }

    String signupBody(String email) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return "{\"email\":\"" + email + "\",\"password\":\"password123\",\"nickname\":\"rl" + suffix
                + "\",\"gender\":\"MALE\",\"grade\":\"C\",\"birthYear\":1995}";
    }

    String loginBody(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    @Test
    void 같은_IP에서_로그인은_10분에_30번까지() throws Exception {
        String ip = newIp();
        for (int i = 0; i < 30; i++) {
            mockMvc.perform(post("/api/v1/auth/login").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody("nobody" + i + "-" + UUID.randomUUID() + "@test.com", "x")))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("other@test.com", "x")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").value("요청이 너무 많아요. 잠시 후 다시 시도해 주세요."));
    }

    @Test
    void 한_계정에_비밀번호를_10번_틀리면_다른_IP에서도_막히고_맞는_비밀번호도_거부() throws Exception {
        String email = "rl-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/signup").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(email)))
                .andExpect(status().isCreated());

        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/auth/login").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, "wrong-" + i)))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email.toUpperCase(), "password123")))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void 성공한_로그인은_계정_실패_횟수에_들어가지_않는다() throws Exception {
        String email = "rl-" + UUID.randomUUID() + "@test.com";
        mockMvc.perform(post("/api/v1/auth/signup").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody(email)))
                .andExpect(status().isCreated());
        for (int i = 0; i < 12; i++) {
            mockMvc.perform(post("/api/v1/auth/login").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, "password123")))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void 같은_IP에서_회원가입은_1시간에_20번까지() throws Exception {
        String ip = newIp();
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(post("/api/v1/auth/signup").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                            .content(signupBody("rl-" + UUID.randomUUID() + "@test.com")))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/v1/auth/signup").with(from(ip)).contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody("rl-" + UUID.randomUUID() + "@test.com")))
                .andExpect(status().isTooManyRequests());
        // 다른 IP는 영향 없음
        mockMvc.perform(post("/api/v1/auth/signup").with(from(newIp())).contentType(MediaType.APPLICATION_JSON)
                        .content(signupBody("rl-" + UUID.randomUUID() + "@test.com")))
                .andExpect(status().isCreated());
    }

    // ---------------- 운영 JWT 키 검사 ----------------

    @Test
    void 테스트의_JWT_키는_application_properties의_로컬_기본값과_같다() {
        // 상수가 설정 파일 기본값과 어긋나면 운영 검사가 기본값을 못 잡는다
        assertThat(jwtProperties.secret()).isEqualTo(JwtProperties.LOCAL_DEV_SECRET);
    }

    @Test
    void 운영에서_JWT_키가_로컬_기본값이면_시작_실패() {
        JwtProperties defaults = new JwtProperties(JwtProperties.LOCAL_DEV_SECRET, Duration.ofMinutes(30), Duration.ofDays(14));
        assertThatThrownBy(() -> new ProductionSecretCheck(defaults))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        JwtProperties random = new JwtProperties("a-random-production-secret-0123456789abcdef", Duration.ofMinutes(30), Duration.ofDays(14));
        new ProductionSecretCheck(random);   // 예외 없음
    }
}
