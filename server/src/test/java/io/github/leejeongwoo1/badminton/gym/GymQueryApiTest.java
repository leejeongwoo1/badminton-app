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
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.Year;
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
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired UserRepository userRepository;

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
        Game playing = teamConfirmedGame(gym, now);
        gameRepository.start(playing.getId(), court2.getId(), now);
        courtRepository.occupy(court2.getId());
        teamConfirmedGame(gym, now);
        gameRepository.save(Game.create(gym.getId(), GameMode.ANY, now));   // 팀 확인 중은 코트 대기 줄에 없다

        mockMvc.perform(authed(get("/api/v1/gyms/{id}/status", gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gymId").value(gym.getId()))
                .andExpect(jsonPath("$.checkedInCount").value(3))
                .andExpect(jsonPath("$.waitingCount").value(1))
                .andExpect(jsonPath("$.waitingGames").value(1))
                .andExpect(jsonPath("$.waitingTeams.length()").value(1))
                .andExpect(jsonPath("$.waitingTeams[0].mode").value("ANY"))
                .andExpect(jsonPath("$.waitingTeams[0].teamA").isEmpty())   // 체크인 안 한 사람에게는 이름 없음
                .andExpect(jsonPath("$.courts.length()").value(3))
                .andExpect(jsonPath("$.courts[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.courts[0].startedAt").isEmpty())
                .andExpect(jsonPath("$.courts[1].courtNumber").value(2))
                .andExpect(jsonPath("$.courts[1].status").value("IN_USE"))
                .andExpect(jsonPath("$.courts[1].startedAt").isNotEmpty());
    }

    /** 4명 확인이 끝나 코트 대기 줄에 선 게임 (참가자 없음) */
    Game teamConfirmedGame(Gym gym, Instant at) {
        Game game = gameRepository.save(Game.create(gym.getId(), GameMode.ANY, at));
        gameRepository.joinCourtQueue(game.getId(), at);
        return game;
    }

    @Test
    void 코트_대기_줄은_4명_확인이_끝난_순서이고_체크인한_사람에게는_이름이_보인다() throws Exception {
        Gym gym = gymNorthOf(0, "대기줄체육관" + nameTag, 1, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Instant now = Instant.now();
        Game later = gameRepository.save(Game.create(gym.getId(), GameMode.MEN_DOUBLES, now.minusSeconds(120)));
        Game earlier = gameRepository.save(Game.create(gym.getId(), GameMode.ANY, now.minusSeconds(60)));
        gameRepository.joinCourtQueue(earlier.getId(), now.minusSeconds(30));   // 늦게 매칭됐어도 먼저 확인을 마침
        gameRepository.joinCourtQueue(later.getId(), now.minusSeconds(10));
        Long[] players = new Long[4];
        for (int i = 0; i < 4; i++) {
            players[i] = fixture.user(Gender.MALE, Grade.C);
            gamePlayerRepository.save(GamePlayer.create(earlier.getId(), players[i], i < 2 ? Team.A : Team.B));
        }
        checkInRepository.save(CheckIn.create(ownerId, gym.getId(), now));

        mockMvc.perform(authed(get("/api/v1/gyms/{id}/status", gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waitingGames").value(2))
                .andExpect(jsonPath("$.waitingTeams[0].gameId").value(earlier.getId()))
                .andExpect(jsonPath("$.waitingTeams[0].teamA.length()").value(2))
                .andExpect(jsonPath("$.waitingTeams[0].teamA[0].nickname").value(nickname(Math.min(players[0], players[1]))))
                .andExpect(jsonPath("$.waitingTeams[1].gameId").value(later.getId()))
                .andExpect(jsonPath("$.waitingTeams[1].mode").value("MEN_DOUBLES"));
    }

    /** 1번 코트에서 게임 중인 체육관. 참가자 4명(A팀 앞 2명, B팀 뒤 2명)의 사용자 번호를 돌려준다 */
    Long[] gymWithGameOnCourt1(Gym gym) {
        Instant now = Instant.now();
        Court court1 = courtRepository.findByGymIdOrderByCourtNumber(gym.getId()).get(0);
        Game game = teamConfirmedGame(gym, now);
        gameRepository.start(game.getId(), court1.getId(), now);
        courtRepository.occupy(court1.getId());
        Long[] players = new Long[4];
        for (int i = 0; i < 4; i++) {
            players[i] = fixture.user(Gender.MALE, Grade.C);
            checkInRepository.save(CheckIn.create(players[i], gym.getId(), now));
            gamePlayerRepository.save(GamePlayer.create(game.getId(), players[i], i < 2 ? Team.A : Team.B));
        }
        return players;
    }

    String nickname(Long userId) {
        return userRepository.findById(userId).orElseThrow().getDisplayNickname();
    }

    @Test
    void 이_체육관에_체크인한_사람에게는_코트별_게임_중인_사람_닉네임이_보인다() throws Exception {
        Gym gym = gymNorthOf(0, "참가자체육관" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Long[] players = gymWithGameOnCourt1(gym);
        checkInRepository.save(CheckIn.create(ownerId, gym.getId(), Instant.now()));   // 보는 사람도 체크인

        mockMvc.perform(authed(get("/api/v1/gyms/{id}/status", gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courts[0].teamA.length()").value(2))
                .andExpect(jsonPath("$.courts[0].teamA[0].nickname").value(nickname(Math.min(players[0], players[1]))))
                .andExpect(jsonPath("$.courts[0].teamB.length()").value(2))
                .andExpect(jsonPath("$.courts[0].teamB[1].userId").value(Math.max(players[2], players[3])))
                .andExpect(jsonPath("$.courts[1].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.courts[1].teamA").isEmpty());
    }

    @Test
    void 체크인_안_했거나_다른_체육관이거나_토큰이_없으면_참가자는_안_보인다() throws Exception {
        Gym gym = gymNorthOf(0, "비공개체육관" + nameTag, 1, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        gymWithGameOnCourt1(gym);

        // 로그인했지만 체크인 안 함
        mockMvc.perform(authed(get("/api/v1/gyms/{id}/status", gym.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courts[0].status").value("IN_USE"))
                .andExpect(jsonPath("$.courts[0].startedAt").isNotEmpty())
                .andExpect(jsonPath("$.courts[0].teamA").isEmpty())
                .andExpect(jsonPath("$.courts[0].teamB").isEmpty());

        // 다른 체육관에 체크인
        Gym other = gymNorthOf(3000, "옆체육관" + nameTag, 1, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        checkInRepository.save(CheckIn.create(ownerId, other.getId(), Instant.now()));
        mockMvc.perform(authed(get("/api/v1/gyms/{id}/status", gym.getId())))
                .andExpect(jsonPath("$.courts[0].teamA").isEmpty());

        // 토큰 없음 (둘러보기)
        mockMvc.perform(get("/api/v1/gyms/{id}/status", gym.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courts[0].teamA").isEmpty());
    }

    @Test
    void 없는_체육관_현황은_404() throws Exception {
        mockMvc.perform(authed(get("/api/v1/gyms/999999999/status")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GYM_NOT_FOUND"));
    }

    // --- 첫 화면 카드 값 (혼잡도·주 급수·주 연령대·종료 임박), 운영 시간 외 제외, 정렬 ---

    @Autowired Clock clock;

    /** 출생연도를 정해 가입하고 그 체육관에 체크인 */
    void checkInMember(Gym gym, Grade grade, Integer birthYear) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long userId = userRepository.save(User.create("card-" + suffix + "@test.com", "hash", "카드" + suffix,
                Gender.MALE, grade, birthYear)).getId();
        checkInRepository.save(CheckIn.create(userId, gym.getId(), Instant.now()));
    }

    MockHttpServletRequestBuilder nearby() {
        return get("/api/v1/gyms").param("lat", String.valueOf(centerLat)).param("lng", String.valueOf(centerLng));
    }

    @Test
    void 주변_목록은_지금_운영_중인_체육관만_나오고_검색에는_닫힌_곳도_나온다() throws Exception {
        LocalTime now = LocalTime.now(clock);
        Gym open = gymNorthOf(0, "운영중" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Gym closed = gymNorthOf(500, "닫힘" + nameTag, 2, now.plusHours(2), now.plusHours(3));

        mockMvc.perform(nearby())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].gymId").value(open.getId()));

        mockMvc.perform(get("/api/v1/gyms").param("query", "닫힘" + nameTag))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].gymId").value(closed.getId()))
                .andExpect(jsonPath("$[0].isOpenNow").value(false));
    }

    @Test
    void 사람_많은_순으로_정렬하고_같으면_가까운_순() throws Exception {
        Gym near = gymNorthOf(0, "가까움" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Gym crowded = gymNorthOf(2000, "붐빔" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Gym tie = gymNorthOf(1000, "동률" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        for (int i = 0; i < 3; i++) {
            checkInMember(crowded, Grade.C, 1995);
        }
        checkInMember(near, Grade.C, 1995);
        checkInMember(tie, Grade.C, 1995);

        mockMvc.perform(nearby().param("sort", "people"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].gymId").value(crowded.getId()))
                .andExpect(jsonPath("$[1].gymId").value(near.getId()))
                .andExpect(jsonPath("$[2].gymId").value(tie.getId()));

        mockMvc.perform(nearby().param("sort", "distance"))
                .andExpect(jsonPath("$[0].gymId").value(near.getId()))
                .andExpect(jsonPath("$[1].gymId").value(tie.getId()))
                .andExpect(jsonPath("$[2].gymId").value(crowded.getId()));

        mockMvc.perform(nearby().param("sort", "rating"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 카드에_거리_km_혼잡도_주_급수_주_연령대가_나온다_토큰_없이도() throws Exception {
        int year = Year.now(clock).getValue();
        // 코트 1면에 12명 → BUSY. 급수 C 7명·B 5명 → C. 28세 6명·33세 4명·출생연도 모름 2명 → 20대 후반
        Gym gym = gymNorthOf(1260, "카드" + nameTag, 1, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        for (int i = 0; i < 6; i++) {
            checkInMember(gym, Grade.C, year - 28);
        }
        checkInMember(gym, Grade.C, year - 33);
        for (int i = 0; i < 3; i++) {
            checkInMember(gym, Grade.B, year - 33);
        }
        checkInMember(gym, Grade.B, null);
        checkInMember(gym, Grade.B, null);

        mockMvc.perform(nearby())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].gymId").value(gym.getId()))
                .andExpect(jsonPath("$[0].distanceKm").value(1.3))
                .andExpect(jsonPath("$[0].checkedInCount").value(12))
                .andExpect(jsonPath("$[0].congestion").value("BUSY"))
                .andExpect(jsonPath("$[0].mainGrade").value("C"))
                .andExpect(jsonPath("$[0].mainAgeGroup").value("20대 후반"))
                .andExpect(jsonPath("$[0].closingInMinutes").isEmpty());
    }

    @Test
    void 출생연도를_아는_인원이_10명_미만이면_주_연령대는_null_아무도_없으면_주_급수도_null() throws Exception {
        Gym few = gymNorthOf(0, "소수" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        Gym empty = gymNorthOf(500, "빈곳" + nameTag, 2, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        for (int i = 0; i < 9; i++) {
            checkInMember(few, Grade.D, 1990);
        }
        checkInMember(few, Grade.D, null);   // 10명이지만 출생연도를 아는 사람은 9명

        mockMvc.perform(nearby())
                .andExpect(jsonPath("$[0].gymId").value(few.getId()))
                .andExpect(jsonPath("$[0].congestion").value("QUIET"))
                .andExpect(jsonPath("$[0].mainGrade").value("D"))
                .andExpect(jsonPath("$[0].mainAgeGroup").isEmpty())
                .andExpect(jsonPath("$[1].gymId").value(empty.getId()))
                .andExpect(jsonPath("$[1].checkedInCount").value(0))
                .andExpect(jsonPath("$[1].congestion").value("QUIET"))
                .andExpect(jsonPath("$[1].mainGrade").isEmpty());
    }

    @Test
    void 종료_1시간_이내면_남은_분이_나온다() throws Exception {
        LocalTime now = LocalTime.now(clock);
        Gym gym = gymNorthOf(0, "곧종료" + nameTag, 2, now.minusHours(2), now.plusMinutes(30));

        mockMvc.perform(nearby())
                .andExpect(jsonPath("$[0].gymId").value(gym.getId()))
                .andExpect(jsonPath("$[0].closingInMinutes", allOf(greaterThanOrEqualTo(29), lessThanOrEqualTo(31))));
    }
}
