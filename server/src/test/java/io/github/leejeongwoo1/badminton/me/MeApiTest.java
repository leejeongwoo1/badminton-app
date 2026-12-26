package io.github.leejeongwoo1.badminton.me;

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
import org.springframework.transaction.annotation.Transactional;

/** JSON 모양 확인: 해당 없는 항목도 키가 빠지지 않고 null로 온다 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class MeApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired MatchingTestFixture fixture;

    @Test
    void 체크인_안_한_사용자는_200과_모두_null() throws Exception {
        Long userId = fixture.user(Gender.MALE, Grade.C);

        mockMvc.perform(get("/api/v1/me/current").header("Authorization", "Bearer " + accessTokenIssuer.issue(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkIn").isEmpty())
                .andExpect(jsonPath("$.queue").isEmpty())
                .andExpect(jsonPath("$.game").isEmpty())
                .andExpect(jsonPath("$.pendingResultGameId").isEmpty())
                .andExpect(jsonPath("$.lastGame").isEmpty())
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void 내_정보는_성별_급수_MMR_확정된_게임_수() throws Exception {
        Long userId = fixture.user(Gender.FEMALE, Grade.B);

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + accessTokenIssuer.issue(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.nickname").isString())
                .andExpect(jsonPath("$.gender").value("FEMALE"))
                .andExpect(jsonPath("$.grade").value("B"))
                .andExpect(jsonPath("$.mmr").value(1400))
                .andExpect(jsonPath("$.gamesPlayed").value(0));
    }

    @Test
    void 내_정보는_토큰이_없으면_401() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void 없는_게임_상세는_404() throws Exception {
        Long userId = fixture.user(Gender.MALE, Grade.C);

        mockMvc.perform(get("/api/v1/games/999999999").header("Authorization", "Bearer " + accessTokenIssuer.issue(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GAME_NOT_FOUND"));
    }
}
