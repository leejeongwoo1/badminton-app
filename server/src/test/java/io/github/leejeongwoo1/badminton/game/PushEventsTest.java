package io.github.leejeongwoo1.badminton.game;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreRequest;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/** 상황마다 누구에게 어떤 푸시가 발행되는지 (발송은 커밋 후라 테스트에서는 발행만 기록해서 확인) */
@SpringBootTest
@Transactional
@RecordApplicationEvents
@Import(MatchingTestFixture.class)
class PushEventsTest {

    @Autowired ApplicationEvents events;
    @Autowired MatchingService matchingService;
    @Autowired QueueService queueService;
    @Autowired CheckInService checkInService;
    @Autowired GameResultService gameResultService;
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired GameRepository gameRepository;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired MatchingTestFixture fixture;

    Long gymId;

    @BeforeEach
    void setUp() {
        gymId = fixture.gym(1);
    }

    List<Long> queued(int n) {
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Long userId = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
            queueService.enqueue(userId, new QueueRequest(List.of(ANY)));
            users.add(userId);
        }
        return users;
    }

    List<PushEvent> pushes(PushType type) {
        return events.stream(PushEvent.class).filter(e -> e.type() == type).toList();
    }

    Long gameOf(Long userId) {
        Long checkInId = checkInService.getCurrent(userId).checkInId();
        return queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, QueueEntryStatus.MATCHED)
                .orElseThrow().getGameId();
    }

    List<Long> team(Long gameId, Team team) {
        return gamePlayerRepository.findByGameId(gameId).stream()
                .filter(p -> p.getTeam() == team).map(GamePlayer::getUserId).toList();
    }

    @Test
    void 매칭되면_코트_배정_또는_코트_대기_알림() {
        List<Long> users = queued(8);   // 코트 1개

        matchingService.run(gymId);

        assertThat(pushes(PushType.COURT_ASSIGNED)).singleElement().satisfies(e -> {
            assertThat(e.body()).isEqualTo("1번 코트에서 바로 게임 시작!");
            assertThat(e.userIds()).hasSize(4);
        });
        assertThat(pushes(PushType.MATCHED_WAITING_COURT)).singleElement().satisfies(e -> {
            assertThat(e.userIds()).hasSize(4).doesNotContainAnyElementsOf(pushes(PushType.COURT_ASSIGNED).get(0).userIds());
            assertThat(users).containsAll(e.userIds());
        });
    }

    @Test
    void 첫_점수는_안_낸_사람에게_요청_확정은_각자의_결과로() {
        List<Long> users = queued(4);
        matchingService.run(gymId);
        Long gameId = gameOf(users.get(0));
        List<Long> teamA = team(gameId, Team.A);
        List<Long> teamB = team(gameId, Team.B);

        gameResultService.submit(teamA.get(0), gameId, new ScoreRequest(21, 18));

        assertThat(pushes(PushType.SCORE_REQUEST)).singleElement().satisfies(e ->
                assertThat(e.userIds()).containsExactlyInAnyOrder(teamA.get(1), teamB.get(0), teamB.get(1)));

        for (Long u : List.of(teamA.get(1), teamB.get(0), teamB.get(1))) {
            gameResultService.submit(u, gameId, new ScoreRequest(21, 18));
        }

        List<PushEvent> results = pushes(PushType.RESULT_CONFIRMED);
        assertThat(results).hasSize(4);
        assertThat(results).filteredOn(e -> teamA.contains(e.userIds().get(0)))
                .extracting(PushEvent::body).containsOnly("21:18 승리! MMR +16");
        assertThat(results).filteredOn(e -> teamB.contains(e.userIds().get(0)))
                .extracting(PushEvent::body).containsOnly("18:21 패배 MMR -16");
    }

    @Test
    void 점수가_다르면_입력한_사람에게_불일치_알림() {
        List<Long> users = queued(4);
        matchingService.run(gymId);
        Long gameId = gameOf(users.get(0));
        gameResultService.submit(users.get(0), gameId, new ScoreRequest(21, 18));
        gameResultService.submit(users.get(1), gameId, new ScoreRequest(18, 21));
        Instant afterTenMinutes = gameRepository.findById(gameId).orElseThrow().getEndedAt().plus(Duration.ofMinutes(10));

        gameResultService.closeCollecting(gameId, afterTenMinutes);

        assertThat(pushes(PushType.SCORE_MISMATCH)).singleElement().satisfies(e ->
                assertThat(e.userIds()).containsExactlyInAnyOrder(users.get(0), users.get(1)));
    }

    @Test
    void 불참_신고와_코트_대기_중_이탈은_남은_사람에게_취소_알림() {
        List<Long> users = queued(8);
        matchingService.run(gymId);
        Long playing = gameOf(users.get(0));
        Long reporter = team(playing, Team.A).get(0);
        Long noShow = team(playing, Team.B).get(0);
        Instant fiveMinutes = gameRepository.findById(playing).orElseThrow().getStartedAt().plus(Duration.ofMinutes(5));

        gameResultService.reportNoShow(reporter, playing, new NoShowRequest(List.of(noShow)), fiveMinutes);

        assertThat(pushes(PushType.GAME_CANCELLED)).singleElement().satisfies(e -> {
            assertThat(e.userIds()).hasSize(3).doesNotContain(noShow).contains(reporter);
            assertThat(e.body()).isEqualTo("참가자 불참으로 다시 매칭할게요");
        });
    }

    @Test
    void 코트_대기_중_한_명이_나가면_나머지_3명에게_알림() {
        List<Long> users = queued(8);
        matchingService.run(gymId);
        Long waitingGame = gameRepository.findByGymIdAndStatusOrderByMatchedAtAscIdAsc(gymId, GameStatus.WAITING_COURT)
                .get(0).getId();
        List<Long> players = gamePlayerRepository.findByGameId(waitingGame).stream().map(GamePlayer::getUserId).toList();

        checkInService.checkOut(players.get(0));

        assertThat(pushes(PushType.GAME_CANCELLED)).singleElement().satisfies(e -> {
            assertThat(e.userIds()).containsExactlyInAnyOrderElementsOf(players.subList(1, 4));
            assertThat(e.body()).isEqualTo("참가자가 나가서 다시 매칭할게요");
        });
    }

    @Test
    void 자동_체크아웃되면_본인에게_알림() {
        Long resting = fixture.checkedIn(gymId, Gender.FEMALE, Grade.D);

        checkInService.checkOutInactive(Instant.now().plus(Duration.ofMinutes(91)));

        assertThat(pushes(PushType.AUTO_CHECKED_OUT)).singleElement().satisfies(e ->
                assertThat(e.userIds()).contains(resting));
    }

    @Test
    void 결과_문구는_내_팀_기준() {
        ScoreSubmission score = ScoreSubmission.create(1L, 1L, 22, 20, Instant.now());

        assertThat(GameResultService.resultMessage(Team.A, score, 14)).isEqualTo("22:20 승리! MMR +14");
        assertThat(GameResultService.resultMessage(Team.B, score, -14)).isEqualTo("20:22 패배 MMR -14");
    }
}
