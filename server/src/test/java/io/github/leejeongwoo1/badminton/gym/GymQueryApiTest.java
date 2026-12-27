package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.support.TestGyms;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.leejeongwoo1.badminton.auth.AccessTokenIssuer;
import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** 체육관 목록(주변·검색)과 현황 API */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MatchingTestFixture.class)
class GymQueryApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired AccessTokenIssuer accessTokenIssuer;
    @Autowired MatchingTestFixture fixture;
    @Autowired GymRepository gymRepository;
    @Autowired CourtRepository courtRepository;
    @Autowired CheckInRepository checkInRepository;
    @Autowired GameRepository gameRepository;
    @Autowired QueueEntryRepository queueEntryRepository;

    String token;
    Long ownerId;
    /** 같은 실행의 다른 테스트가 만든 체육관과 겹치지 않도록, 매번 다른 곳(바다 위 임의 지점)을 중심으로 삼는다 */
    double centerLat;
    double centerLng;
    String nameTag;

    @BeforeEach
    void setUp() {
        ownerId = fixture.user(Gender.MALE, Grade.C);
        token = "Bearer " + accessTokenIssuer.issue(ownerId);
        centerLat = ThreadLocalRandom.current().nextDouble(-50, -40);
        centerLng = ThreadLocalRandom.current().nextDouble(-140, -120);
        nameTag = UUID.randomUUID().toString().substring(0, 8);
    }

    /** 중심에서 북쪽으로 meters만큼 떨어진 곳에 체육관 */
    Gym gymNorthOf(double meters, String name, int courts, LocalTime open, LocalTime close) {
        double lat = centerLat + meters / 111_320.0;
        Gym gym = TestGyms.saveApproved(gymRepository, name, "테스트 주소",
                BigDecimal.valueOf(lat).setScale(6, RoundingMode.HALF_UP),
                BigDecimal.valueOf(centerLng).setScale(6, RoundingMode.HALF_UP),
                100, open, close, ownerId);
        for (int n = 1; n <= courts; n++) {
            courtRepository.save(Court.create(gym, n));
        }
        return gym;
    }

    MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", token);
    }

    @Test
    void 주변_체육관은_반경_안만_가까운_순으로_거리_코트수_체크인인원과_함께() throws Exception {
        Gym far = gymNorthOf(1000, "먼체육관" + nameTag, 4, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Gym near = gymNorthOf(0, "가까운체육관" + nameTag, 6, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        gymNorthOf(8000, "반경밖체육관" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        checkInRepository.save(CheckIn.create(fixture.user(Gender.MALE, Grade.C), near.getId(), Instant.now()));
        checkInRepository.save(CheckIn.create(fixture.user(Gender.FEMALE, Grade.D), near.getId(), Instant.now()));

        mockMvc.perform(authed(get("/api/v1/gyms")
                        .param("lat", String.valueOf(centerLat)).param("lng", String.valueOf(centerLng))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].gymId").value(near.getId()))
                .andExpect(jsonPath("$[0].distanceM", allOf(greaterThanOrEqualTo(0), lessThanOrEqualTo(2))))
                .andExpect(jsonPath("$[0].courtCount").value(6))
                .andExpect(jsonPath("$[0].checkedInCount").value(2))
                .andExpect(jsonPath("$[0].isOpenNow").value(true))
                .andExpect(jsonPath("$[0].openTime").value("00:00"))
                .andExpect(jsonPath("$[0].latitude").exists())
                .andExpect(jsonPath("$[1].gymId").value(far.getId()))
                .andExpect(jsonPath("$[1].distanceM", allOf(greaterThanOrEqualTo(995), lessThanOrEqualTo(1005))))
                .andExpect(jsonPath("$[1].checkedInCount").value(0));

        // 반경을 넓히면 8km 밖 체육관도 나온다
        mockMvc.perform(authed(get("/api/v1/gyms")
                        .param("lat", String.valueOf(centerLat)).param("lng", String.valueOf(centerLng))
                        .param("radiusKm", "10")))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void 이름_검색은_위치_없이도_되고_거리는_null() throws Exception {
        Gym gym = gymNorthOf(0, "검색용 " + nameTag.toUpperCase() + " 체육관", 3, LocalTime.of(6, 0), LocalTime.of(22, 0));

        mockMvc.perform(authed(get("/api/v1/gyms").param("query", nameTag.toLowerCase())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].gymId").value(gym.getId()))
                .andExpect(jsonPath("$[0].distanceM").isEmpty())
                .andExpect(jsonPath("$[0].openTime").value("06:00"))
                .andExpect(jsonPath("$[0].closeTime").value("22:00"));
    }

    @Test
    void 검색어의_퍼센트는_와일드카드가_아니라_글자로_찾는다() throws Exception {
        gymNorthOf(0, "퍼센트없는체육관" + nameTag, 1, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);

        mockMvc.perform(authed(get("/api/v1/gyms").param("query", "%")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", everyItem(containsString("%"))));
    }

    @Test
    void 위치도_검색어도_없거나_반경이_범위를_벗어나면_400() throws Exception {
        mockMvc.perform(authed(get("/api/v1/gyms")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(authed(get("/api/v1/gyms").param("lat", "37.5")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authed(get("/api/v1/gyms").param("lat", "37.5").param("lng", "127").param("radiusKm", "21")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 체육관_현황은_체크인_대기_인원과_코트별_상태_게임_시작_시각() throws Exception {
        Gym gym = gymNorthOf(0, "현황체육관" + nameTag, 3, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Instant now = Instant.now();
        // 체크인 3명 중 1명은 매칭 대기
        Long waitingCheckInId = checkInRepository.save(CheckIn.create(fixture.user(Gender.MALE, Grade.C), gym.getId(), now)).getId();
        checkInRepository.save(CheckIn.create(fixture.user(Gender.MALE, Grade.C), gym.getId(), now));
        checkInRepository.save(CheckIn.create(fixture.user(Gender.MALE, Grade.C), gym.getId(), now));
        queueEntryRepository.save(QueueEntry.create(waitingCheckInId, Set.of(GameMode.ANY), now));
        // 2번 코트에서 게임 중, 코트를 기다리는 게임 1개
        Court court2 = courtRepository.findByGymIdOrderByCourtNumber(gym.getId()).get(1);
        Game playing = gameRepository.save(Game.create(gym.getId(), GameMode.ANY, now));
        gameRepository.start(playing.getId(), court2.getId(), now);
        courtRepository.occupy(court2.getId());
        gameRepository.save(Game.create(gym.getId(), GameMode.ANY, now));

        mockMvc.perform(authed(get("/api/v1/gyms/{id}/status", gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gymId").value(gym.getId()))
                .andExpect(jsonPath("$.checkedInCount").value(3))
                .andExpect(jsonPath("$.waitingCount").value(1))
                .andExpect(jsonPath("$.waitingGames").value(1))
                .andExpect(jsonPath("$.courts.length()").value(3))
                .andExpect(jsonPath("$.courts[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.courts[0].startedAt").isEmpty())
                .andExpect(jsonPath("$.courts[1].courtNumber").value(2))
                .andExpect(jsonPath("$.courts[1].status").value("IN_USE"))
                .andExpect(jsonPath("$.courts[1].startedAt").isNotEmpty());
    }

    @Test
    void 없는_체육관_현황은_404() throws Exception {
        mockMvc.perform(authed(get("/api/v1/gyms/999999999/status")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GYM_NOT_FOUND"));
    }
}
