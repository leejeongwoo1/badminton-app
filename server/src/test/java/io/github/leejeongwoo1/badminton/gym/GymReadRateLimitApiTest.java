package io.github.leejeongwoo1.badminton.gym;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/**
 * 토큰 없는 체육관 조회(둘러보기)는 IP당 1분에 120번까지. 로그인한 사용자는 제한 없음.
 * 다른 테스트와 겹치지 않게 이 클래스만 쓰는 IP를 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class GymReadRateLimitApiTest {

    static final int LIMIT = 120;

    @Autowired MockMvc mockMvc;
    @Autowired MatchingTestFixture fixture;
    @Autowired AccessTokenIssuer accessTokenIssuer;

    static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    @Test
    void 토큰_없이는_같은_IP에서_1분에_120번까지() throws Exception {
        Long gymId = fixture.gym(1);
        String ip = "203.0.113.10";
        for (int i = 0; i < LIMIT; i++) {
            // 목록·상세·현황이 한 횟수를 같이 쓴다
            var request = switch (i % 3) {
                case 0 -> get("/api/v1/gyms/{id}", gymId);
                case 1 -> get("/api/v1/gyms/{id}/status", gymId);
                default -> get("/api/v1/gyms").param("query", "체육관");
            };
            mockMvc.perform(request.with(from(ip))).andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/gyms/{id}/status", gymId).with(from(ip)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        // 다른 IP는 영향 없음
        mockMvc.perform(get("/api/v1/gyms/{id}/status", gymId).with(from("203.0.113.11"))).andExpect(status().isOk());
    }

    @Test
    void 로그인한_사용자는_제한하지_않는다() throws Exception {
        Long gymId = fixture.gym(1);
        String ip = "203.0.113.20";
        String bearer = "Bearer " + accessTokenIssuer.issue(fixture.user(Gender.MALE, Grade.C));
        for (int i = 0; i <= LIMIT; i++) {
            mockMvc.perform(get("/api/v1/gyms/{id}/status", gymId).with(from(ip)).header("Authorization", bearer))
                    .andExpect(status().isOk());
        }
    }
}
