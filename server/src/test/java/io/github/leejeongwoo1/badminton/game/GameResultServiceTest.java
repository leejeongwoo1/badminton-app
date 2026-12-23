package io.github.leejeongwoo1.badminton.game;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreResponse;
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

/** 실제 DB: 매칭 → 게임 시작 → 불참 신고 / 점수 제출 → 확정·불일치·무효 */
@SpringBootTest
@Transactional
@Import(MatchingTestFixture.class)
class GameResultServiceTest {

    static final ScoreRequest A_WINS = new ScoreRequest(21, 18);
    static final ScoreRequest B_WINS = new ScoreRequest(15, 21);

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
        matchingService.run(gymId);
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

    // ---------------- 점수 제출 ----------------

    @Test
    void 첫_점수_제출이면_게임이_끝나고_코트가_반납된다() {
        Long submitter = teamA.get(0);

        ScoreResponse response = gameResultService.submit(submitter, gameId, A_WINS, startedPlus(15));

        assertThat(response.gameStatus()).isEqualTo(GameStatus.COLLECTING_SCORES);
        assertThat(response.resultDeadline()).isEqualTo(startedPlus(15).plus(Duration.ofMinutes(10)));
        assertThat(game().getStatus()).isEqualTo(GameStatus.COLLECTING_SCORES);
        assertThat(courtRepository.findById(game().getCourtId()).orElseThrow().getStatus()).isEqualTo(CourtStatus.AVAILABLE);
        assertThat(status(submitter)).isEqualTo(CheckInStatus.RESTING);          // 낸 사람은 바로 휴식
        assertThat(List.of(teamA.get(1), teamB.get(0), teamB.get(1)))
                .allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.AWAITING_RESULT));
        // 안 낸 사람은 다음 매칭 불가
        assertError(() -> queueService.enqueue(teamB.get(0), new QueueRequest(List.of(ANY))), ErrorCode.RESULT_PENDING);
    }

    @Test
    void 점수_규칙_위반_참가자_아님_중복_제출은_거부() {
        Long outsider = fixture.checkedIn(gymId, Gender.FEMALE, Grade.D);

        assertError(() -> gameResultService.submit(teamA.get(0), gameId, new ScoreRequest(21, 20), startedPlus(15)),
                ErrorCode.INVALID_SCORE);
        assertError(() -> gameResultService.submit(outsider, gameId, A_WINS, startedPlus(15)), ErrorCode.NOT_PARTICIPANT);
        gameResultService.submit(teamA.get(0), gameId, A_WINS, startedPlus(15));
        assertError(() -> gameResultService.submit(teamA.get(0), gameId, A_WINS, startedPlus(16)),
                ErrorCode.ALREADY_SUBMITTED);
        assertError(() -> gameResultService.submit(teamA.get(0), 999_999_999L, A_WINS, startedPlus(16)),
                ErrorCode.GAME_NOT_FOUND);
    }

    @Test
    void 네_명이_모두_같은_점수를_내면_즉시_확정되고_MMR이_반영된다() {
        List<Long> all = List.of(teamA.get(0), teamA.get(1), teamB.get(0), teamB.get(1));
        ScoreResponse last = null;
        for (Long u : all) {
            last = gameResultService.submit(u, gameId, A_WINS, startedPlus(15));
        }

        assertThat(last.gameStatus()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(game().getTeamAScore()).isEqualTo(21);
        assertThat(game().getTeamBScore()).isEqualTo(18);
        assertThat(teamA).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1216));
        assertThat(teamB).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1184));
        assertThat(gamePlayerRepository.findByGameId(gameId)).allSatisfy(p -> {
            assertThat(p.getMmrBefore()).isEqualTo(1200);
            assertThat(p.getMmrAfter()).isEqualTo(p.getTeam() == Team.A ? 1216 : 1184);
        });
        assertThat(all).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.RESTING));
    }

    @Test
    void 네_명_점수가_다르면_불일치_수정해서_같아지면_확정() {
        gameResultService.submit(teamA.get(0), gameId, A_WINS, startedPlus(15));
        gameResultService.submit(teamA.get(1), gameId, A_WINS, startedPlus(15));
        gameResultService.submit(teamB.get(0), gameId, A_WINS, startedPlus(15));
        ScoreResponse disputed = gameResultService.submit(teamB.get(1), gameId, B_WINS, startedPlus(15));

        assertThat(disputed.gameStatus()).isEqualTo(GameStatus.DISPUTED);
        assertThat(disputed.resultDeadline()).isEqualTo(endedPlus(20));

        ScoreResponse fixed = gameResultService.updateMine(teamB.get(1), gameId, A_WINS, startedPlus(17));

        assertThat(fixed.gameStatus()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(teamA).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1216));
    }

    @Test
    void 십_분이_지나면_한_명만_냈어도_확정되고_안_낸_사람은_휴식으로_풀린다() {
        gameResultService.submit(teamB.get(0), gameId, B_WINS, startedPlus(15));

        gameResultService.closeCollecting(gameId, endedPlus(9));   // 아직 10분 전 → 그대로
        assertThat(game().getStatus()).isEqualTo(GameStatus.COLLECTING_SCORES);

        gameResultService.closeCollecting(gameId, endedPlus(10));

        assertThat(game().getStatus()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(teamB).allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1216));
        assertThat(teamA).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.RESTING));
    }

    @Test
    void 십_분_뒤_불일치면_DISPUTED_이십_분까지_안_맞으면_무효() {
        gameResultService.submit(teamA.get(0), gameId, A_WINS, startedPlus(15));
        gameResultService.submit(teamB.get(0), gameId, B_WINS, startedPlus(15));

        gameResultService.closeCollecting(gameId, endedPlus(10));
        assertThat(game().getStatus()).isEqualTo(GameStatus.DISPUTED);
        assertThat(List.of(teamA.get(1), teamB.get(1)))
                .allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.RESTING));
        // 불일치 중에는 안 낸 사람이 새로 낼 수 없다 (이미 낸 사람의 수정만)
        assertError(() -> gameResultService.submit(teamA.get(1), gameId, A_WINS, endedPlus(12)), ErrorCode.RESULT_CLOSED);
        assertError(() -> gameResultService.updateMine(teamA.get(1), gameId, A_WINS, endedPlus(12)),
                ErrorCode.SCORE_NOT_SUBMITTED);

        gameResultService.closeDisputed(gameId, endedPlus(20));

        assertThat(game().getStatus()).isEqualTo(GameStatus.VOIDED);
        assertThat(List.of(teamA.get(0), teamA.get(1), teamB.get(0), teamB.get(1)))
                .allSatisfy(u -> assertThat(mmr(u)).isEqualTo(1200));
        assertError(() -> gameResultService.updateMine(teamA.get(0), gameId, B_WINS, endedPlus(21)), ErrorCode.RESULT_CLOSED);
    }

    @Test
    void 게임이_끝나면_반납된_코트가_다음_대기_게임에_배정된다() {
        Long firstGame = gameId;
        List<Long> firstTeamA = teamA;
        Long secondGame = startGame();   // 코트가 1개라 코트 대기
        gameId = secondGame;
        assertThat(game().getStatus()).isEqualTo(GameStatus.WAITING_COURT);

        gameId = firstGame;
        gameResultService.submit(firstTeamA.get(0), firstGame, A_WINS, startedPlus(15));
        matchingService.run(gymId);       // 실제로는 커밋 후 MatchingRequestedEvent로 실행

        gameId = secondGame;
        assertThat(game().getStatus()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(List.of(teamA.get(0), teamB.get(0))).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.PLAYING));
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
        // 폐기된 게임에는 점수를 낼 수 없다
        assertError(() -> gameResultService.submit(teamA.get(0), gameId, A_WINS, startedPlus(6)), ErrorCode.RESULT_CLOSED);
    }

    // ---------------- 방치된 게임 ----------------

    @Test
    void 점수_없이_40분이_지나면_무효_코트_반납_참가자_휴식() {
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
