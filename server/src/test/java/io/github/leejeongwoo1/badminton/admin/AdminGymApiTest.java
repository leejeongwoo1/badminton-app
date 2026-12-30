package io.github.leejeongwoo1.badminton.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.gym.GymApprovalStatus;
import io.github.leejeongwoo1.badminton.gym.GymManagerId;
import io.github.leejeongwoo1.badminton.gym.GymManagerRepository;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.gym.GymReview;
import io.github.leejeongwoo1.badminton.gym.GymReviewRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.Role;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** 체육관 승인제: 신청 → (ADMIN) 대기 목록 → 승인/반려, 이력·푸시·권한 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@RecordApplicationEvents
@Import(MatchingTestFixture.class)
class AdminGymApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired MatchingTestFixture fixture;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository userRepository;
    @Autowired GymRepository gymRepository;
    @Autowired GymReviewRepository gymReviewRepository;
    @Autowired GymManagerRepository gymManagerRepository;
    @Autowired ApplicationEvents events;
    @Autowired EntityManager entityManager;

    Long admin;
    Long applicant;
    BigDecimal lat;
    BigDecimal lng;

    @BeforeEach
    void setUp() {
        admin = fixture.user(Gender.MALE, Grade.C);
        // ADMIN은 API로 줄 수 없어서 DB에서 직접 (README와 같은 방법)
        jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", admin);
        entityManager.clear(); // 테스트는 한 트랜잭션이라 이미 읽은 사용자(USER)가 캐시에 남아 있다
        applicant = fixture.user(Gender.FEMALE, Grade.D);
        // 다른 테스트의 체육관과 50m 안에서 겹치지 않게 무작위 좌표
        lat = BigDecimal.valueOf(35 + ThreadLocalRandom.current().nextDouble(0, 1)).setScale(6, RoundingMode.HALF_UP);
        lng = BigDecimal.valueOf(128 + ThreadLocalRandom.current().nextDouble(0, 1)).setScale(6, RoundingMode.HALF_UP);
    }

    MockHttpServletRequestBuilder as(Long userId, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + accessTokenIssuer.issue(userId));
    }

    String gymName;

    /** 신청자가 체육관을 신청하고 gymId를 돌려준다 */
    long apply() throws Exception {
        gymName = "승인테스트" + UUID.randomUUID().toString().substring(0, 6);
        String body = """
                {"name":"%s","address":"부산시 테스트로 1","latitude":%s,"longitude":%s,"authRadiusM":100,
                 "openTime":"00:00","closeTime":"00:00","courtCount":3,"phone":"051-123-4567"}
                """.formatted(gymName, lat, lng);
        String json = mockMvc.perform(as(applicant, post("/api/v1/gyms"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.gymId")).longValue();
    }

    List<PushEvent> pushes(PushType type) {
        return events.stream(PushEvent.class).filter(e -> e.type() == type).toList();
    }

    @Test
    void 신청하면_ADMIN에게_푸시_승인_전에는_목록_상세_현황_체크인에_안_나오고_신청자만_내_신청에서_본다() throws Exception {
        long gymId = apply();

        assertThat(pushes(PushType.GYM_APPLIED)).singleElement()
                .satisfies(e -> assertThat(e.userIds()).contains(admin).doesNotContain(applicant));

        mockMvc.perform(get("/api/v1/gyms").param("lat", lat.toString()).param("lng", lng.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.gymId == %d)]".formatted(gymId)).isEmpty());
        mockMvc.perform(get("/api/v1/gyms").param("query", gymName))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/gyms/{id}", gymId)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/gyms/{id}/status", gymId)).andExpect(status().isNotFound());
        mockMvc.perform(as(applicant, post("/api/v1/gyms/{id}/check-ins", gymId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":%s,\"longitude\":%s}".formatted(lat, lng)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GYM_NOT_FOUND"));

        mockMvc.perform(as(applicant, get("/api/v1/users/me/gyms")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].gymId").value(gymId))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].rejectReason").isEmpty());
    }

    @Test
    void ADMIN은_대기_목록에서_신청_정보를_본다() throws Exception {
        long gymId = apply();
        mockMvc.perform(as(admin, get("/api/v1/admin/gyms").param("status", "PENDING")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.gymId == %d)].phone".formatted(gymId)).value("051-123-4567"))
                .andExpect(jsonPath("$[?(@.gymId == %d)].courtCount".formatted(gymId)).value(3))
                .andExpect(jsonPath("$[?(@.gymId == %d)].applicant.userId".formatted(gymId)).value(applicant.intValue()))
                .andExpect(jsonPath("$[?(@.gymId == %d)].status".formatted(gymId)).value("PENDING"));
        // status를 안 주면 PENDING
        mockMvc.perform(as(admin, get("/api/v1/admin/gyms")))
                .andExpect(jsonPath("$[?(@.gymId == %d)]".formatted(gymId)).isNotEmpty());
        mockMvc.perform(as(admin, get("/api/v1/admin/gyms").param("status", "WHATEVER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 승인하면_목록에_나오고_신청자가_관리자가_되고_이력과_푸시가_남는다_두번째는_409() throws Exception {
        long gymId = apply();

        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/approve", gymId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(gymRepository.findById(gymId).orElseThrow().getStatus()).isEqualTo(GymApprovalStatus.APPROVED);
        List<GymReview> reviews = gymReviewRepository.findByGymIdInOrderByReviewedAtDescIdDesc(List.of(gymId));
        assertThat(reviews).singleElement().satisfies(r -> {
            assertThat(r.getReviewerId()).isEqualTo(admin);
            assertThat(r.getResult()).isEqualTo(GymApprovalStatus.APPROVED);
            assertThat(r.getReason()).isNull();
            assertThat(r.getReviewedAt()).isNotNull();
        });
        assertThat(gymManagerRepository.existsById(new GymManagerId(applicant, gymId))).isTrue();
        assertThat(pushes(PushType.GYM_APPROVED)).singleElement()
                .satisfies(e -> assertThat(e.userIds()).containsExactly(applicant));
        mockMvc.perform(get("/api/v1/gyms/{id}", gymId)).andExpect(status().isOk());

        // 이미 처리됨 → 승인·반려 모두 409, 이력은 그대로 1건
        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/approve", gymId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GYM_NOT_PENDING"));
        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/reject", gymId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"늦은 반려\"}"))
                .andExpect(status().isConflict());
        assertThat(gymReviewRepository.findByGymIdInOrderByReviewedAtDescIdDesc(List.of(gymId))).hasSize(1);
    }

    @Test
    void 반려는_사유가_필수_반려하면_신청자에게_사유와_푸시() throws Exception {
        long gymId = apply();

        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/reject", gymId))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/reject", gymId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());
        assertThat(gymRepository.findById(gymId).orElseThrow().getStatus()).isEqualTo(GymApprovalStatus.PENDING);

        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/reject", gymId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"  대표번호로 연락이 안 돼요.  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reason").value("대표번호로 연락이 안 돼요."));

        assertThat(gymReviewRepository.findByGymIdInOrderByReviewedAtDescIdDesc(List.of(gymId))).singleElement()
                .satisfies(r -> {
                    assertThat(r.getResult()).isEqualTo(GymApprovalStatus.REJECTED);
                    assertThat(r.getReason()).isEqualTo("대표번호로 연락이 안 돼요.");
                    assertThat(r.getReviewerId()).isEqualTo(admin);
                });
        assertThat(pushes(PushType.GYM_REJECTED)).singleElement()
                .satisfies(e -> {
                    assertThat(e.userIds()).containsExactly(applicant);
                    assertThat(e.body()).contains("대표번호로 연락이 안 돼요.");
                });
        assertThat(gymManagerRepository.existsById(new GymManagerId(applicant, gymId))).isFalse();
        mockMvc.perform(get("/api/v1/gyms/{id}", gymId)).andExpect(status().isNotFound());

        mockMvc.perform(as(applicant, get("/api/v1/users/me/gyms")))
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].rejectReason").value("대표번호로 연락이 안 돼요."));
        // 처리된 목록에서도 보인다 (마지막 처리 포함)
        mockMvc.perform(as(admin, get("/api/v1/admin/gyms").param("status", "REJECTED")))
                .andExpect(jsonPath("$[?(@.gymId == %d)].lastReview.reason".formatted(gymId))
                        .value("대표번호로 연락이 안 돼요."));
    }

    @Test
    void 없는_체육관은_404() throws Exception {
        mockMvc.perform(as(admin, post("/api/v1/admin/gyms/{id}/approve", Long.MAX_VALUE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GYM_NOT_FOUND"));
    }

    @Test
    void 일반_사용자는_관리자_API를_못_쓴다_403() throws Exception {
        long gymId = apply();
        mockMvc.perform(as(applicant, get("/api/v1/admin/gyms")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ADMIN"));
        mockMvc.perform(as(applicant, post("/api/v1/admin/gyms/{id}/approve", gymId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ADMIN"));
        mockMvc.perform(as(applicant, post("/api/v1/admin/gyms/{id}/reject", gymId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_ADMIN"));
        assertThat(gymRepository.findById(gymId).orElseThrow().getStatus()).isEqualTo(GymApprovalStatus.PENDING);
    }

    @Test
    void ADMIN이었다가_DB에서_USER로_바꾸면_바로_403() throws Exception {
        jdbc.update("UPDATE users SET role = 'USER' WHERE id = ?", admin);
        entityManager.clear();
        mockMvc.perform(as(admin, get("/api/v1/admin/gyms"))).andExpect(status().isForbidden());
    }

    @Test
    void 내_정보에_역할이_나온다_가입할_때_역할을_보내도_USER() throws Exception {
        mockMvc.perform(as(admin, get("/api/v1/users/me"))).andExpect(jsonPath("$.role").value("ADMIN"));
        mockMvc.perform(as(applicant, get("/api/v1/users/me"))).andExpect(jsonPath("$.role").value("USER"));

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "role-" + suffix + "@test.com";
        mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .with(r -> {
                            r.setRemoteAddr("198.18.0." + ThreadLocalRandom.current().nextInt(1, 250));
                            return r;
                        })
                        .content("""
                                {"email":"%s","password":"password123","nickname":"역할%s","gender":"MALE",
                                 "grade":"C","birthYear":1995,"role":"ADMIN"}""".formatted(email, suffix)))
                .andExpect(status().isCreated());
        assertThat(userRepository.findByEmail(email).orElseThrow().getRole()).isEqualTo(Role.USER);
    }

    @Test
    void 대표번호는_필수이고_형식을_검사한다() throws Exception {
        for (String phone : new String[] {"", "abc", "12345", "010-1234-56789", "03-123-4567"}) {
            mockMvc.perform(as(applicant, post("/api/v1/gyms")).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"번호테스트","address":"주소","latitude":%s,"longitude":%s,"authRadiusM":100,
                                     "openTime":"00:00","closeTime":"00:00","courtCount":3,"phone":"%s"}
                                    """.formatted(lat, lng, phone)))
                    .andExpect(status().isBadRequest());
        }
    }
}
