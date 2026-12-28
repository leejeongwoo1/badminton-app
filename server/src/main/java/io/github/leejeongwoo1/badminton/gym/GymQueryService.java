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
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 체육관 조회 (주변 목록, 이름 검색, 현황). 읽기만 한다. 승인된 체육관만 나온다. */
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
    private final Clock clock;

    /** 내 위치에서 radiusKm 안의 체육관, 가까운 순 (최대 50개) */
    public List<GymSummaryResponse> findNearby(double lat, double lng, double radiusKm) {
        double radiusM = radiusKm * 1000;
        // 1) 위도·경도 사각형으로 DB에서 먼저 거른다 (경도 1도의 거리는 위도에 따라 줄어든다)
        double dLat = radiusM / METERS_PER_DEGREE_LAT;
        double dLng = radiusM / (METERS_PER_DEGREE_LAT * Math.max(Math.cos(Math.toRadians(lat)), 0.01));
        List<Gym> candidates = gymRepository.findByLatitudeBetweenAndLongitudeBetweenAndStatus(
                decimal(lat - dLat), decimal(lat + dLat), decimal(lng - dLng), decimal(lng + dLng),
                GymApprovalStatus.APPROVED);

        // 2) 실제 거리로 원 안만 남기고 가까운 순으로
        record WithDistance(Gym gym, double distanceM) {
        }
        List<WithDistance> nearby = candidates.stream()
                .map(g -> new WithDistance(g, GeoDistance.meters(
                        lat, lng, g.getLatitude().doubleValue(), g.getLongitude().doubleValue())))
                .filter(w -> w.distanceM() <= radiusM)
                .sorted(Comparator.comparingDouble(WithDistance::distanceM))
                .limit(MAX_RESULTS)
                .toList();

        Map<Gym, Integer> distances = nearby.stream()
                .collect(Collectors.toMap(WithDistance::gym, w -> (int) Math.round(w.distanceM())));
        return summarize(nearby.stream().map(WithDistance::gym).toList(), distances::get);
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
        // 코트를 쓰는 건 IN_PROGRESS 게임뿐 (첫 점수 제출 = 게임 종료 = 코트 반납)
        Map<Long, Game> gameByCourt = gameRepository
                .findByGymIdAndStatusOrderByMatchedAtAscIdAsc(gymId, GameStatus.IN_PROGRESS).stream()
                .filter(g -> g.getCourtId() != null)
                .collect(Collectors.toMap(Game::getCourtId, Function.identity(), (a, b) -> a));
        Map<Long, List<GamePlayer>> playersByGame = isCheckedInHere(viewerId, gymId)
                ? playersOf(gameByCourt.values())
                : Map.of();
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
                gameRepository.countByGymIdAndStatus(gymId, GameStatus.WAITING_COURT));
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
        Map<Long, Long> checkedInCounts = count(checkInRepository.countActiveByGymIds(ids));
        LocalTime now = LocalTime.now(clock);
        return gyms.stream()
                .map(g -> new GymSummaryResponse(
                        g.getId(), g.getName(), g.getAddress(), g.getLatitude(), g.getLongitude(),
                        distanceM.apply(g),
                        g.getOpenTime().format(HH_MM), g.getCloseTime().format(HH_MM),
                        OperatingHours.isOpen(g.getOpenTime(), g.getCloseTime(), now),
                        courtCounts.getOrDefault(g.getId(), 0L),
                        checkedInCounts.getOrDefault(g.getId(), 0L)))
                .toList();
    }

    private static Map<Long, Long> count(List<GymCount> rows) {
        return rows.stream().collect(Collectors.toMap(GymCount::gymId, GymCount::count));
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}
