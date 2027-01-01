package io.github.leejeongwoo1.badminton.game;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ResultResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.CourtStatus;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/** 실제 DB: 매칭 → 게임 시작 → 불참 신고 / 승패 고르기 → 확정·무효 */
@SpringBootTest
@Transactional
@Import(MatchingTestFixture.class)
class GameResultServiceTest {

    @Autowired GameResultService gameResultService;
    @Autowired MatchingService matchingService;
    @Autowired QueueService queueService;
    @Autowired CheckInService checkInService;
    @Autowired GameRepository gameRepository;
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired CourtRepository courtRepository;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired UserRepository userRepository;
    @Autowired MatchingTestFixture fixture;

    Long gymId;
    Long gameId;
    List<Long> teamA;
    List<Long> teamB;

    @BeforeEach
    void setUp() {
        gymId = fixture.gym(1);
        gameId = startGame();
    }

    /** C급(MMR 1200) 4명을 대기열에 넣고 매칭 → 시작된 게임 번호. teamA/teamB에 참가자를 채운다 */
    Long startGame() {
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Long userId = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
            queueService.enqueue(userId, new QueueRequest(List.of(ANY)));
            users.add(userId);
        }
        fixture.matchAndConfirm(gymId);
        Long checkInId = checkInService.getCurrent(users.get(0)).checkInId();
        Long id = queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, QueueEntryStatus.MATCHED)
                .orElseThrow().getGameId();
        List<GamePlayer> players = gamePlayerRepository.findByGameId(id);
        teamA = players.stream().filter(p -> p.getTeam() == Team.A).map(GamePlayer::getUserId).toList();
        teamB = players.stream().filter(p -> p.getTeam() == Team.B).map(GamePlayer::getUserId).toList();
        return id;
    }

    Game game() {
        return gameRepository.findById(gameId).orElseThrow();
    }

    CheckInStatus status(Long userId) {
        return checkInService.getCurrent(userId).status();
    }

    int mmr(Long userId) {
        return userRepository.findById(userId).orElseThrow().getMmr();
    }

    Instant startedPlus(long minutes) {
        return game().getStartedAt().plus(Duration.ofMinutes(minutes));
    }

    Instant endedPlus(long minutes) {
        return game().getEndedAt().plus(Duration.ofMinutes(minutes));
    }

    static void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(code);
    }

    // ---------------- 승패 고르기 ----------------

    /** teamA가 이겼다고 고른다 (A팀은 WIN, B팀은 LOSS) */
    ResultResponse aWins(Long userId, Instant now) {
        return gameResultService.report(userId, gameId, teamA.contains(userId) ? GameResult.WIN : GameResult.LOSS, now);
    }

    ResultResponse bWins(Long userId, Instant now) {
        return gameResultService.report(userId, gameId, teamB.contains(userId) ? GameResult.WIN : GameResult.LOSS, now);
    }

    List<Long> all() {
        return List.of(teamA.get(0), teamA.get(1), teamB.get(0), teamB.get(1));
    }

    @Test
    void 처음_고르면_게임이_끝나고_코트_반납_네_명_모두_바로_휴식() {
        ResultResponse response = aWins(teamA.get(0), startedPlus(15));

        assertThat(response.status()).isEqualTo(GameStatus.ENDED);
        assertThat(game().getStatus()).isEqualTo(GameStatus.ENDED);
        assertThat(game().getEndedAt()).isEqualTo(startedPlus(15));
        assertThat(courtRepository.findById(game().getCourtId()).orElseThrow().getStatus()).isEqualTo(CourtStatus.AVAILABLE);
        assertThat(all()).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.RESTING));
        // 안 고른 사람도 바로 다음 매칭 가능
        queueService.enqueue(teamB.get(0), new QueueRequest(List.of(ANY)));
        assertThat(status(teamB.get(0))).isEqualTo(CheckInStatus.QUEUED);
    }

    @Test
    void 참가자_아님_중복_코트_대기_중은_거부() {
        Long outsider = fixture.checkedIn(gymId, Gender.FEMALE, Grade.D);

        assertError(() -> aWins(outsider, startedPlus(15)), ErrorCode.NOT_PARTICIPANT);
        aWins(teamA.get(0), startedPlus(15));
        assertError(() -> bWins(teamA.get(0), startedPlus(16)), ErrorCode.ALREADY_SUBMITTED);   // 수정 없음
        assertError(() -> gameResultService.report(teamA.get(0), 999_999_999L, GameResult.WIN, startedPlus(16)),
                ErrorCode.GAME_NOT_FOUND);

        startGame();                  // 방금 반납된 코트(1개)에서 바로 시작
        gameId = startGame();         // 코트가 없어 코트 대기
        assertThat(game().getStatus()).isEqualTo(GameStatus.WAITING_COURT);
        assertError(() -> aWins(teamA.get(0), Instant.now()), ErrorCode.INVALID_GAME_STATUS);
    }

    @Test
    void 네_명이_모두_같은_결과면_즉시_확정되고_MMR이_반영된다() {
        ResultResponse last = null;
        for (Long u : all()) {
            last = aWins(u, startedPlus(15));
        }

        assertThat(last.status()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(game().getWinnerTeam()).isEqualTo(Team.A);
        assertThat(teamA).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1216));
        assertThat(teamB).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1184));
        assertThat(gamePlayerRepository.findByGameId(gameId)).allSatisfy(p -> {
            assertThat(p.getMmrBefore()).isEqualTo(1200);
            assertThat(p.getMmrAfter()).isEqualTo(p.getTeam() == Team.A ? 1216 : 1184);
            assertThat(p.getReportedResult()).isEqualTo(p.getTeam() == Team.A ? GameResult.WIN : GameResult.LOSS);
        });
    }

    @Test
    void 네_명_중_한_명이라도_다르면_즉시_무효_MMR_그대로() {
        aWins(teamA.get(0), startedPlus(15));
        aWins(teamA.get(1), startedPlus(15));
        aWins(teamB.get(0), startedPlus(15));
        ResultResponse last = bWins(teamB.get(1), startedPlus(16));   // B팀 한 명은 자기 팀이 이겼다고

        assertThat(last.status()).isEqualTo(GameStatus.VOIDED);
        assertThat(game().getWinnerTeam()).isNull();
        assertThat(all()).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1200));
    }

    @Test
    void 둘_다_이겼어요를_고른_두_팀은_불일치() {
        gameResultService.report(teamA.get(0), gameId, GameResult.WIN, startedPlus(15));
        gameResultService.report(teamB.get(0), gameId, GameResult.WIN, startedPlus(15));

        gameResultService.closeCollecting(gameId, endedPlus(10));

        assertThat(game().getStatus()).isEqualTo(GameStatus.VOIDED);
    }

    @Test
    void 마감되면_한_명만_골랐어도_그_결과로_확정() {
        bWins(teamB.get(0), startedPlus(15));

        gameResultService.closeCollecting(gameId, endedPlus(9));   // 아직 10분 전 → 그대로
        assertThat(game().getStatus()).isEqualTo(GameStatus.ENDED);

        gameResultService.closeCollecting(gameId, endedPlus(10));

        assertThat(game().getStatus()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(game().getWinnerTeam()).isEqualTo(Team.B);
        assertThat(teamB).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1216));
        // 마감 뒤에는 고를 수 없다
        assertError(() -> bWins(teamA.get(0), endedPlus(11)), ErrorCode.INVALID_GAME_STATUS);
    }

    @Test
    void 같은_팀_두_명이_같은_결과를_고르고_마감되면_확정() {
        aWins(teamA.get(0), startedPlus(15));
        aWins(teamB.get(1), startedPlus(15));   // B팀은 졌어요

        gameResultService.closeCollecting(gameId, endedPlus(10));

        assertThat(game().getStatus()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(game().getWinnerTeam()).isEqualTo(Team.A);
    }

    @Test
    void 게임이_끝나면_반납된_코트가_다음_대기_게임에_배정된다() {
        Long firstGame = gameId;
        List<Long> firstTeamA = teamA;
        List<Long> firstTeamB = teamB;
        Long secondGame = startGame();   // 코트가 1개라 코트 대기
        gameId = secondGame;
        assertThat(game().getStatus()).isEqualTo(GameStatus.WAITING_COURT);

        gameId = firstGame;
        gameResultService.report(firstTeamA.get(0), firstGame, GameResult.WIN, startedPlus(15));
        fixture.matchAndConfirm(gymId);       // 실제로는 커밋 후 MatchingRequestedEvent로 실행

        gameId = secondGame;
        assertThat(game().getStatus()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(List.of(teamA.get(0), teamB.get(0))).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.PLAYING));
        assertThat(firstTeamB).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.RESTING));
    }

    // ---------------- 불참 신고 ----------------

    @Test
    void 불참_신고는_시작_3분_후부터_10분까지만() {
        NoShowRequest request = new NoShowRequest(List.of(teamB.get(0)));

        assertError(() -> gameResultService.reportNoShow(teamA.get(0), gameId, request, startedPlus(2)), ErrorCode.TOO_EARLY);
        assertError(() -> gameResultService.reportNoShow(teamA.get(0), gameId,
                request, startedPlus(10).plusSeconds(1)), ErrorCode.TOO_LATE);
        assertError(() -> gameResultService.reportNoShow(teamA.get(0), gameId,
                new NoShowRequest(List.of(teamA.get(0))), startedPlus(5)), ErrorCode.INVALID_NO_SHOW);   // 본인 신고
        assertError(() -> gameResultService.reportNoShow(teamA.get(0), gameId,
                new NoShowRequest(List.of()), startedPlus(5)), ErrorCode.INVALID_NO_SHOW);
    }

    @Test
    void 불참_신고하면_게임_폐기_불참자는_휴식_나머지는_원래_순번으로_다시_대기() {
        Long noShow = teamB.get(0);
        List<Long> others = List.of(teamA.get(0), teamA.get(1), teamB.get(1));
        Instant enqueuedAt = queueEntryOf(others.get(0), QueueEntryStatus.MATCHED).getEnqueuedAt();

        gameResultService.reportNoShow(teamA.get(0), gameId, new NoShowRequest(List.of(noShow)), startedPlus(5));

        assertThat(game().getStatus()).isEqualTo(GameStatus.CANCELLED);
        assertThat(courtRepository.findById(game().getCourtId()).orElseThrow().getStatus()).isEqualTo(CourtStatus.AVAILABLE);
        assertThat(status(noShow)).isEqualTo(CheckInStatus.RESTING);
        assertThat(gamePlayerRepository.findById(new GamePlayerId(gameId, noShow)).orElseThrow().isNoShow()).isTrue();
        assertThat(others).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED));
        assertThat(queueEntryOf(others.get(0), QueueEntryStatus.WAITING).getEnqueuedAt()).isEqualTo(enqueuedAt);
        // 폐기된 게임에는 승패를 고를 수 없다
        assertError(() -> aWins(teamA.get(0), startedPlus(6)), ErrorCode.INVALID_GAME_STATUS);
    }

    // ---------------- 방치된 게임 ----------------

    @Test
    void 승패_없이_40분이_지나면_무효_코트_반납_참가자_휴식() {
        gameResultService.voidAbandoned(gameId, startedPlus(39));
        assertThat(game().getStatus()).isEqualTo(GameStatus.IN_PROGRESS);

        gameResultService.voidAbandoned(gameId, startedPlus(41));

        assertThat(game().getStatus()).isEqualTo(GameStatus.VOIDED);
        assertThat(courtRepository.findById(game().getCourtId()).orElseThrow().getStatus()).isEqualTo(CourtStatus.AVAILABLE);
        assertThat(List.of(teamA.get(0), teamB.get(1))).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.RESTING));
    }

    QueueEntry queueEntryOf(Long userId, QueueEntryStatus status) {
        Long checkInId = checkInService.getCurrent(userId).checkInId();
        return queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, status).orElseThrow();
    }
}
