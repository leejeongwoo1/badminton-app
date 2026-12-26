package io.github.leejeongwoo1.badminton.global;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.global.security.ProductionSecretCheck;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영과 같은 prod 프로필로 띄웠을 때: 개발용 기능·관리용 엔드포인트가 없고, 운영 안전 검사가 켜져 있다.
 * (DB는 테스트 컨테이너, 비밀 값은 가짜. FCM 키는 비워서 로그로만 발송)
 */
@SpringBootTest(properties = {
        "JWT_SECRET=prod-profile-test-secret-0123456789abcdefghijklmnop",
        "DB_URL=jdbc:postgresql://unused/unused", "DB_USERNAME=unused", "DB_PASSWORD=unused",
        "FCM_CREDENTIALS_FILE="})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class ProductionProfileTest {

    @Autowired ApplicationContext context;
    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired MatchingTestFixture fixture;

    String token() {
        return "Bearer " + accessTokenIssuer.issue(fixture.user(Gender.MALE, Grade.C));
    }

    @Test
    void 운영에는_개발용_dev_패키지_빈이_하나도_없다() {
        for (String name : context.getBeanDefinitionNames()) {
            Class<?> type = context.getType(name);
            assertThat(type == null ? "" : type.getName()).as(name)
                    .doesNotStartWith("io.github.leejeongwoo1.badminton.dev.");
        }
    }

    @Test
    void 운영_안전_검사가_켜져_있다() {
        assertThat(context.getBeanNamesForType(ProductionSecretCheck.class)).hasSize(1);
    }

    @Test
    void 운영에서_봇_API는_로그인해도_404() throws Exception {
        mockMvc.perform(post("/api/v1/dev/gyms/{gymId}/bots", fixture.gym(1)).header("Authorization", token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"count\": 4}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void 운영에서도_헬스_체크는_토큰_없이_UP만() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    /** 관리용 actuator 엔드포인트: 토큰 없으면 401, 로그인한 사용자도 404 (노출 안 함) */
    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/beans", "/actuator/configprops",
            "/actuator/heapdump", "/actuator/threaddump", "/actuator/loggers", "/actuator/metrics",
            "/actuator/mappings", "/actuator/shutdown", "/actuator/health/db"})
    void 운영에서_관리용_엔드포인트는_막혀_있다(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).header("Authorization", token())).andExpect(status().isNotFound());
    }

    @Test
    void 운영에서는_Fly_Client_IP_헤더로_요청자를_구분한다() throws Exception {
        String ip = "203.0.113." + (int) (Math.random() * 250);
        String body = "{\"email\":\"nobody-" + UUID.randomUUID() + "@test.com\",\"password\":\"wrong-password\"}";
        // 이메일을 매번 바꿔 계정 기준 제한은 피하고, IP 기준(10분 30번)만 확인
        for (int i = 0; i < 30; i++) {
            String each = body.replace("nobody-", "nobody" + i + "-");
            mockMvc.perform(post("/api/v1/auth/login").header("Fly-Client-IP", ip)
                            .contentType(MediaType.APPLICATION_JSON).content(each))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login").header("Fly-Client-IP", ip)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        // 다른 IP는 영향 없음
        mockMvc.perform(post("/api/v1/auth/login").header("Fly-Client-IP", ip + "1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }
}
