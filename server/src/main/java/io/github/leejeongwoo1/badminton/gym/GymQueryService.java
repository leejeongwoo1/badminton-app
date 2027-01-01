package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.GeoDistance;
import io.github.leejeongwoo1.badminton.checkin.OperatingHours;
import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.game.dto.GamePlayerView;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.dto.GymStatusResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymSummaryResponse;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 체육관 조회 (주변 목록, 이름 검색, 현황). 읽기만 한다. 승인된 체육관만 나온다 (주변 목록은 지금 운영 중인 곳만). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GymQueryService {

    public static final double DEFAULT_RADIUS_KM = 5;
    public static final double MAX_RADIUS_KM = 20;
    private static final int MAX_RESULTS = 50;
    private static final double METERS_PER_DEGREE_LAT = 111_320;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final CheckInRepository checkInRepository;
    private final QueueEntryRepository queueEntryRepository;
    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;
    private final UserRepository userRepository;
    private final GymCrowdStats crowdStats;
    private final Clock clock;

    /**
     * 내 위치에서 radiusKm 안의, 지금 운영 중인 체육관 (최대 50개).
     * 정렬: DISTANCE = 가까운 순, PEOPLE = 체크인 인원 많은 순(같으면 가까운 순)
     */
    public List<GymSummaryResponse> findNearby(double lat, double lng, double radiusKm, GymSort sort) {
        double radiusM = radiusKm * 1000;
        // 1) 위도·경도 사각형으로 DB에서 먼저 거른다 (경도 1도의 거리는 위도에 따라 줄어든다)
        double dLat = radiusM / METERS_PER_DEGREE_LAT;
        double dLng = radiusM / (METERS_PER_DEGREE_LAT * Math.max(Math.cos(Math.toRadians(lat)), 0.01));
        List<Gym> candidates = gymRepository.findByLatitudeBetweenAndLongitudeBetweenAndStatus(
                decimal(lat - dLat), decimal(lat + dLat), decimal(lng - dLng), decimal(lng + dLng),
                GymApprovalStatus.APPROVED);

        // 2) 실제 거리로 원 안이면서 지금 운영 중인 곳만
        LocalTime now = LocalTime.now(clock);
        Map<Gym, Integer> distances = new HashMap<>();
        for (Gym g : candidates) {
            double meters = GeoDistance.meters(lat, lng, g.getLatitude().doubleValue(), g.getLongitude().doubleValue());
            if (meters <= radiusM && OperatingHours.isOpen(g.getOpenTime(), g.getCloseTime(), now)) {
                distances.put(g, (int) Math.round(meters));
            }
        }

        // 3) 인원 정렬은 인원을 알아야 해서 모두 요약한 뒤 정렬하고 자른다 (반경 20km 안이라 많지 않다)
        Comparator<GymSummaryResponse> byDistance = Comparator.comparing(GymSummaryResponse::distanceM)
                .thenComparing(GymSummaryResponse::gymId);
        Comparator<GymSummaryResponse> order = sort == GymSort.PEOPLE
                ? Comparator.comparingLong(GymSummaryResponse::checkedInCount).reversed().thenComparing(byDistance)
                : byDistance;
        return summarize(List.copyOf(distances.keySet()), distances::get).stream()
                .sorted(order)
                .limit(MAX_RESULTS)
                .toList();
    }

    /** 이름 검색 (위치 권한이 없는 사용자용). 이름 순, 최대 50개. 내 위치를 주면 거리도 채운다. */
    public List<GymSummaryResponse> search(String query, Double lat, Double lng) {
        String escaped = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        List<Gym> gyms = gymRepository.searchByName("%" + escaped + "%", Limit.of(MAX_RESULTS));
        Function<Gym, Integer> distance = (lat == null || lng == null) ? g -> null
                : g -> (int) Math.round(GeoDistance.meters(
                        lat, lng, g.getLatitude().doubleValue(), g.getLongitude().doubleValue()));
        return summarize(gyms, distance);
    }

    /**
     * 체육관 현황: 체크인 인원, 대기 인원, 코트별 상태.
     * 보는 사람(viewerId, 토큰 없으면 null)이 이 체육관에 체크인해 있으면 코트별 참가자 닉네임도 (같은 체육관 사람은 눈으로도 보는 정보)
     */
    public GymStatusResponse getStatus(Long gymId, Long viewerId) {
        if (!gymRepository.existsByIdAndStatus(gymId, GymApprovalStatus.APPROVED)) {
            throw new BusinessException(ErrorCode.GYM_NOT_FOUND);
        }
        // 코트를 쓰는 건 IN_PROGRESS 게임뿐 (처음 고른 승패 = 게임 종료 = 코트 반납)
        Map<Long, Game> gameByCourt = gameRepository
                .findByGymIdAndStatusOrderByMatchedAtAscIdAsc(gymId, GameStatus.IN_PROGRESS).stream()
                .filter(g -> g.getCourtId() != null)
                .collect(Collectors.toMap(Game::getCourtId, Function.identity(), (a, b) -> a));
        List<Game> courtQueue = gameRepository.findCourtQueue(gymId);
        List<Game> shown = new ArrayList<>(gameByCourt.values());
        shown.addAll(courtQueue);
        Map<Long, List<GamePlayer>> playersByGame = isCheckedInHere(viewerId, gymId) ? playersOf(shown) : Map.of();
        Map<Long, String> nicknames = nicknamesOf(playersByGame);
        List<GymStatusResponse.CourtItem> courts = courtRepository.findByGymIdOrderByCourtNumber(gymId).stream()
                .map(c -> {
                    Game game = c.getStatus() == CourtStatus.IN_USE ? gameByCourt.get(c.getId()) : null;
                    List<GamePlayer> players = game == null ? null : playersByGame.get(game.getId());
                    return new GymStatusResponse.CourtItem(
                            c.getCourtNumber(), c.getStatus(),
                            game == null ? null : game.getStartedAt(),
                            team(players, Team.A, nicknames), team(players, Team.B, nicknames));
                })
                .toList();
        long checkedIn = count(checkInRepository.countActiveByGymIds(List.of(gymId))).getOrDefault(gymId, 0L);
        return new GymStatusResponse(
                gymId,
                checkedIn,
                queueEntryRepository.countWaitingByGymId(gymId),
                courts,
                courtQueue.size(),
                courtQueue.stream()
                        .map(g -> {
                            List<GamePlayer> players = playersByGame.get(g.getId());
                            return new GymStatusResponse.WaitingTeam(g.getId(), g.getMode(),
                                    team(players, Team.A, nicknames), team(players, Team.B, nicknames));
                        })
                        .toList());
    }

    private boolean isCheckedInHere(Long viewerId, Long gymId) {
        return viewerId != null && checkInRepository.findByUserIdAndCheckedOutAtIsNull(viewerId)
                .filter(c -> c.getGymId().equals(gymId))
                .isPresent();
    }

    private Map<Long, List<GamePlayer>> playersOf(Collection<Game> games) {
        if (games.isEmpty()) {
            return Map.of();
        }
        return gamePlayerRepository.findByGameIdIn(games.stream().map(Game::getId).toList()).stream()
                .collect(Collectors.groupingBy(GamePlayer::getGameId));
    }

    private Map<Long, String> nicknamesOf(Map<Long, List<GamePlayer>> playersByGame) {
        List<Long> userIds = playersByGame.values().stream().flatMap(List::stream).map(GamePlayer::getUserId).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, User::getDisplayNickname));   // 탈퇴한 사람은 "탈퇴한 사용자"
    }

    /** 참가자를 못 보는 경우(players == null)는 null */
    private static List<GamePlayerView> team(List<GamePlayer> players, Team team, Map<Long, String> nicknames) {
        if (players == null) {
            return null;
        }
        return players.stream()
                .filter(p -> p.getTeam() == team)
                .sorted(Comparator.comparing(GamePlayer::getUserId))
                .map(p -> new GamePlayerView(p.getUserId(), nicknames.get(p.getUserId())))
                .toList();
    }

    private List<GymSummaryResponse> summarize(List<Gym> gyms, Function<Gym, Integer> distanceM) {
        if (gyms.isEmpty()) {
            return List.of();
        }
        List<Long> ids = gyms.stream().map(Gym::getId).toList();
        Map<Long, Long> courtCounts = count(courtRepository.countByGymIds(ids));
        Map<Long, List<GymMemberProfile>> members = checkInRepository.findActiveMemberProfiles(ids).stream()
                .collect(Collectors.groupingBy(GymMemberProfile::gymId));
        LocalTime now = LocalTime.now(clock);
        int currentYear = Year.now(clock).getValue();
        return gyms.stream()
                .map(g -> {
                    List<GymMemberProfile> people = members.getOrDefault(g.getId(), List.of());
                    long courts = courtCounts.getOrDefault(g.getId(), 0L);
                    Integer distance = distanceM.apply(g);
                    return new GymSummaryResponse(
                            g.getId(), g.getName(), g.getAddress(), g.getLatitude(), g.getLongitude(),
                            distance,
                            g.getOpenTime().format(HH_MM), g.getCloseTime().format(HH_MM),
                            OperatingHours.isOpen(g.getOpenTime(), g.getCloseTime(), now),
                            courts,
                            people.size(),
                            distance == null ? null
                                    : BigDecimal.valueOf(distance).divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP),
                            crowdStats.congestion(people.size(), courts),
                            GymCrowdStats.mainGrade(people.stream().map(GymMemberProfile::grade).toList()),
                            GymCrowdStats.mainAgeGroup(
                                    people.stream().map(GymMemberProfile::birthYear).toList(), currentYear),
                            GymCrowdStats.closingInMinutes(g.getOpenTime(), g.getCloseTime(), now));
                })
                .toList();
    }

    private static Map<Long, Long> count(List<GymCount> rows) {
        return rows.stream().collect(Collectors.toMap(GymCount::gymId, GymCount::count));
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}
