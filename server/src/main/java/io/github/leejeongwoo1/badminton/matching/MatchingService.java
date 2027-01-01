package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.gym.Court;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 체육관 단위 매칭 + 코트 배정. (팀 확인·해산은 TeamService)
 * 체육관 행을 잠그고(GymRepository.lockById) 실행하므로 같은 체육관에서는 한 번에 하나씩만 돈다.
 * 매칭 취소·체크아웃과 겹치는 경우는 조건부 UPDATE의 바뀐 행 수로 알아채고 그 시도만 롤백한다.
 */
@Slf4j
@Service
public class MatchingService {

    /** 한 번 실행에서 시도할 최대 횟수 (게임 생성 + 충돌 재시도). 무한 반복 방지용 */
    private static final int MAX_ATTEMPTS = 50;

    private final GymRepository gymRepository;
    private final QueueEntryRepository queueEntryRepository;
    private final CheckInRepository checkInRepository;
    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;
    private final CourtRepository courtRepository;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public MatchingService(GymRepository gymRepository, QueueEntryRepository queueEntryRepository,
                           CheckInRepository checkInRepository, GameRepository gameRepository,
                           GamePlayerRepository gamePlayerRepository, CourtRepository courtRepository,
                           ApplicationEventPublisher events, PlatformTransactionManager transactionManager,
                           Clock clock) {
        this.gymRepository = gymRepository;
        this.queueEntryRepository = queueEntryRepository;
        this.checkInRepository = checkInRepository;
        this.gameRepository = gameRepository;
        this.gamePlayerRepository = gamePlayerRepository;
        this.courtRepository = courtRepository;
        this.events = events;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * 체육관의 코트 배정 → 매칭을 더 이상 만들 게임이 없을 때까지 반복.
     * 한 번의 시도 = 한 트랜잭션 (충돌하면 그 시도만 롤백하고 다시 조회).
     * 만든 게임 수를 돌려준다.
     */
    public int run(Long gymId) {
        int created = 0;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            try {
                Boolean matched = transactionTemplate.execute(status -> matchOnce(gymId));
                if (!Boolean.TRUE.equals(matched)) {
                    return created;
                }
                created++;
            } catch (MatchConflictException e) {
                log.debug("매칭 충돌, 다시 시도 (gymId={}): {}", gymId, e.getMessage());
            }
        }
        log.warn("매칭 시도 횟수 초과 (gymId={})", gymId);
        return created;
    }

    /** 체육관 잠금 → 빈 코트 배정 → 게임 1개 매칭(팀 확인 단계로) */
    private boolean matchOnce(Long gymId) {
        if (gymRepository.lockById(gymId).isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        assignCourts(gymId, now);

        Optional<Match> match = Matcher.findMatch(loadCandidates(gymId), now);
        if (match.isEmpty()) {
            return false;
        }
        Long gameId = createGame(gymId, match.get(), now);
        events.publishEvent(PushEvent.of(playerUserIds(gameId), PushType.TEAM_FORMED,
                "팀이 정해졌어요! 3분 안에 확인해 주세요", gameId));
        return true;
    }

    private List<Long> playerUserIds(Long gameId) {
        return gamePlayerRepository.findByGameId(gameId).stream().map(GamePlayer::getUserId).toList();
    }

    private List<MatchCandidate> loadCandidates(Long gymId) {
        List<CandidateRow> rows = queueEntryRepository.findCandidates(gymId);
        if (rows.size() < 4) {
            return List.of();
        }
        Map<Long, Set<GameMode>> modes = new HashMap<>();
        for (Object[] row : queueEntryRepository.findModes(rows.stream().map(CandidateRow::queueEntryId).toList())) {
            modes.computeIfAbsent((Long) row[0], id -> EnumSet.noneOf(GameMode.class)).add((GameMode) row[1]);
        }
        return rows.stream()
                .map(r -> new MatchCandidate(r.queueEntryId(), r.checkInId(), r.userId(), r.gender(), r.mmr(),
                        r.enqueuedAt(), modes.getOrDefault(r.queueEntryId(), Set.of())))
                .toList();
    }

    /** 매칭 성사: 게임(CONFIRMING) + 참가자 저장, 대기열 4건 MATCHED, 체크인 4건 MATCHED */
    private Long createGame(Long gymId, Match match, Instant now) {
        Game game = gameRepository.saveAndFlush(Game.create(gymId, match.mode(), now));
        match.teamA().forEach(p -> gamePlayerRepository.save(GamePlayer.create(game.getId(), p.userId(), Team.A)));
        match.teamB().forEach(p -> gamePlayerRepository.save(GamePlayer.create(game.getId(), p.userId(), Team.B)));

        List<MatchCandidate> players = match.players();
        int entries = queueEntryRepository.markMatched(
                players.stream().map(MatchCandidate::queueEntryId).toList(), game.getId(), now);
        if (entries != players.size()) {
            throw new MatchConflictException("대기열 항목 " + entries + "/" + players.size() + "건만 매칭됨");
        }
        int checkIns = checkInRepository.changeStatus(
                players.stream().map(MatchCandidate::checkInId).toList(), CheckInStatus.QUEUED, CheckInStatus.MATCHED);
        if (checkIns != players.size()) {
            throw new MatchConflictException("체크인 " + checkIns + "/" + players.size() + "건만 매칭됨");
        }
        log.info("매칭 성사 gymId={} gameId={} mode={}", gymId, game.getId(), match.mode());
        return game.getId();
    }

    /**
     * 코트 대기 줄(4명 확인 끝난 순서)의 게임을 빈 코트(번호 순)에 배정 = 게임 시작. 시작된 게임 번호를 돌려준다.
     * 체육관을 잠근 트랜잭션 안에서 불러야 한다.
     */
    List<Long> assignCourts(Long gymId, Instant now) {
        List<Long> started = new ArrayList<>();
        List<Game> waiting = gameRepository.findCourtQueue(gymId);
        if (waiting.isEmpty()) {
            return started;
        }
        List<Court> free = courtRepository.findAvailable(gymId);
        for (int i = 0; i < Math.min(waiting.size(), free.size()); i++) {
            Long gameId = waiting.get(i).getId();
            Long courtId = free.get(i).getId();
            if (courtRepository.occupy(courtId) == 0 || gameRepository.start(gameId, courtId, now) == 0) {
                throw new MatchConflictException("코트 배정 실패 gameId=" + gameId);
            }
            List<Long> checkInIds = queueEntryRepository.findByGameId(gameId).stream()
                    .filter(q -> q.getStatus() == QueueEntryStatus.MATCHED)
                    .map(QueueEntry::getCheckInId)
                    .toList();
            if (checkInIds.size() != 4 || checkInRepository.startPlaying(checkInIds, now) != 4) {
                throw new MatchConflictException("게임 시작 인원 불일치 gameId=" + gameId);
            }
            log.info("게임 시작 gymId={} gameId={} courtId={}", gymId, gameId, courtId);
            events.publishEvent(PushEvent.of(playerUserIds(gameId), PushType.COURT_ASSIGNED,
                    free.get(i).getCourtNumber() + "번 코트에서 바로 게임 시작!", gameId));
            started.add(gameId);
        }
        return started;
    }

    /** 스케줄러용: 매칭 대기자 또는 코트 대기 게임이 있는 체육관 */
    @Transactional(readOnly = true)
    public Set<Long> gymsToProcess() {
        Set<Long> gymIds = new TreeSet<>(queueEntryRepository.findGymIdsWithWaiting());
        gymIds.addAll(gameRepository.findGymIdsWithStatus(GameStatus.WAITING_COURT));
        return gymIds;
    }
}
