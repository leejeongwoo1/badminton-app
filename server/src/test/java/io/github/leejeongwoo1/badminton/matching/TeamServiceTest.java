package io.github.leejeongwoo1.badminton.matching;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameQueryService;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameResult;
import io.github.leejeongwoo1.badminton.game.GameResultService;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.LeaveReason;
import io.github.leejeongwoo1.badminton.game.dto.GameDetailResponse;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.game.dto.TeamConfirmResponse;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.me.MeService;
import io.github.leejeongwoo1.badminton.push.PushEvent;
import io.github.leejeongwoo1.badminton.push.PushType;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/** 팀 확인 단계: 3분 안에 4명 확인 → 코트 대기 줄(확인 끝난 순서), 빠지기·시간 초과·체크아웃 → 팀 해산 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
@Import(MatchingTestFixture.class)
class TeamServiceTest {

    @Autowired TeamService teamService;
    @Autowired MatchingService matchingService;
    @Autowired QueueService queueService;
    @Autowired CheckInService checkInService;
    @Autowired GameResultService gameResultService;
    @Autowired GameQueryService gameQueryService;
    @Autowired MeService meService;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired GameRepository gameRepository;
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired MatchingTestFixture fixture;
    @Autowired ApplicationEvents events;

    List<Long> queued(Long gymId, int n) {
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Long userId = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
            queueService.enqueue(userId, new QueueRequest(List.of(ANY)));
            users.add(userId);
        }
        return users;
    }

    /** 대기자 4명으로 팀 확인 중인 게임 하나 */
    record Team4(Long gymId, Long gameId, List<Long> users) {
    }

    Team4 confirmingTeam(int courts) {
        Long gymId = fixture.gym(courts);
        List<Long> users = queued(gymId, 4);
        matchingService.run(gymId);
        return new Team4(gymId, gameOf(users.get(0)), users);
    }

    Long gameOf(Long userId) {
        Long checkInId = checkInService.getCurrent(userId).checkInId();
        return queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, QueueEntryStatus.MATCHED)
                .orElseThrow().getGameId();
    }

    Game game(Long gameId) {
        return gameRepository.findById(gameId).orElseThrow();
    }

    CheckInStatus status(Long userId) {
        return checkInService.getCurrent(userId).status();
    }

    QueueEntry latestEntry(Long userId) {
        Long checkInId = checkInService.getCurrent(userId).checkInId();
        return queueEntryRepository.findAll().stream()
                .filter(q -> q.getCheckInId().equals(checkInId))
                .max((a, b) -> Long.compare(a.getId(), b.getId())).orElseThrow();
    }

    GamePlayer player(Long gameId, Long userId) {
        return gamePlayerRepository.findByGameId(gameId).stream()
                .filter(p -> p.getUserId().equals(userId)).findFirst().orElseThrow();
    }

    List<PushEvent> pushes(PushType type) {
        return events.stream(PushEvent.class).filter(e -> e.type() == type).toList();
    }

    void assertError(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(code);
    }

    @Test
    void 매칭되면_4명에게_팀_확정_알림() {
        Team4 t = confirmingTeam(1);

        assertThat(pushes(PushType.TEAM_FORMED)).singleElement().satisfies(e -> {
            assertThat(e.body()).isEqualTo("팀이 정해졌어요! 3분 안에 확인해 주세요");
            assertThat(e.userIds()).containsExactlyInAnyOrderElementsOf(t.users());
        });
        assertThat(pushes(PushType.MATCHED_WAITING_COURT)).isEmpty();
        assertThat(pushes(PushType.COURT_ASSIGNED)).isEmpty();   // 빈 코트가 있어도 확인 전에는 시작하지 않는다
    }

    @Test
    void 확인_인원이_쌓이고_여러_번_눌러도_한_번이고_4번째_확인에_빈_코트로_게임_시작() {
        Team4 t = confirmingTeam(1);

        assertThat(teamService.confirm(t.users().get(0), t.gameId()))
                .isEqualTo(new TeamConfirmResponse(t.gameId(), GameStatus.CONFIRMING, 1));
        assertThat(teamService.confirm(t.users().get(0), t.gameId()).confirmedCount()).isEqualTo(1);
        teamService.confirm(t.users().get(1), t.gameId());
        teamService.confirm(t.users().get(2), t.gameId());
        assertThat(game(t.gameId()).getStatus()).isEqualTo(GameStatus.CONFIRMING);

        TeamConfirmResponse last = teamService.confirm(t.users().get(3), t.gameId());

        assertThat(last).isEqualTo(new TeamConfirmResponse(t.gameId(), GameStatus.IN_PROGRESS, 4));
        assertThat(game(t.gameId()).getTeamConfirmedAt()).isNotNull();
        assertThat(t.users()).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.PLAYING));
        assertThat(pushes(PushType.COURT_ASSIGNED)).hasSize(1);
        assertThat(pushes(PushType.MATCHED_WAITING_COURT)).isEmpty();
        // 다 끝난 뒤 다시 눌러도 에러 없이 지금 상태
        assertThat(teamService.confirm(t.users().get(0), t.gameId()).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void 빈_코트가_없으면_4명_확인_후_코트_대기_알림() {
        Long gymId = fixture.gym(1);
        queued(gymId, 4);
        fixture.matchAndConfirm(gymId);          // 첫 팀이 코트 사용 중
        List<Long> users = queued(gymId, 4);
        matchingService.run(gymId);
        Long gameId = gameOf(users.get(0));

        users.forEach(u -> teamService.confirm(u, gameId));

        assertThat(game(gameId).getStatus()).isEqualTo(GameStatus.WAITING_COURT);
        assertThat(pushes(PushType.MATCHED_WAITING_COURT)).singleElement().satisfies(e -> {
            assertThat(e.body()).isEqualTo("4명 모두 확인했어요! 코트가 비면 바로 알려드릴게요");
            assertThat(e.userIds()).containsExactlyInAnyOrderElementsOf(users);
        });
    }

    @Test
    void 코트_대기_줄은_매칭된_순서가_아니라_4명_확인을_먼저_마친_순서() {
        Long gymId = fixture.gym(1);
        List<Long> first = queued(gymId, 4);
        fixture.matchAndConfirm(gymId);          // 1번 코트 사용 중
        List<Long> early = queued(gymId, 4);
        matchingService.run(gymId);
        List<Long> late = queued(gymId, 4);
        matchingService.run(gymId);
        Long earlyGame = gameOf(early.get(0));
        Long lateGame = gameOf(late.get(0));
        assertThat(game(earlyGame).getMatchedAt()).isBeforeOrEqualTo(game(lateGame).getMatchedAt());

        Instant now = Instant.now();
        late.forEach(u -> teamService.confirm(u, lateGame, now));                    // 늦게 매칭된 팀이 먼저 확인
        early.forEach(u -> teamService.confirm(u, earlyGame, now.plusSeconds(5)));

        assertThat(gameRepository.findCourtQueue(gymId)).extracting(Game::getId).containsExactly(lateGame, earlyGame);

        // 코트가 비면 맨 앞(먼저 확인한) 팀이 들어간다
        gameResultService.report(first.get(0), gameOf(first.get(0)), new ResultRequest(GameResult.WIN));
        matchingService.run(gymId);   // 실제로는 코트 반납 커밋 후 MatchingRequestedEvent로 실행
        assertThat(game(lateGame).getStatus()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game(earlyGame).getStatus()).isEqualTo(GameStatus.WAITING_COURT);
    }

    @Test
    void 확인_전에는_나_말고_3명의_이름과_급수를_숨기고_4명_확인_후_공개() {
        Team4 t = confirmingTeam(1);
        Long me = t.users().get(0);
        teamService.confirm(t.users().get(1), t.gameId());

        GameSummary summary = meService.getCurrent(me).game();
        assertThat(summary.status()).isEqualTo(GameStatus.CONFIRMING);
        assertThat(summary.confirmDeadline()).isEqualTo(game(t.gameId()).getMatchedAt().plusSeconds(180));
        List<GameSummary.Player> all = Stream.concat(summary.teamA().stream(), summary.teamB().stream()).toList();
        assertThat(all).hasSize(4);
        assertThat(all).filteredOn(p -> p.userId() != null).singleElement().satisfies(p -> {
            assertThat(p.userId()).isEqualTo(me);
            assertThat(p.nickname()).startsWith("매칭");
            assertThat(p.grade()).isEqualTo(Grade.C);
            assertThat(p.teamConfirmed()).isFalse();
        });
        assertThat(all).filteredOn(p -> p.userId() == null)
                .allSatisfy(p -> {
                    assertThat(p.nickname()).isNull();
                    assertThat(p.grade()).isNull();
                })
                .filteredOn(GameSummary.Player::teamConfirmed).hasSize(1);   // 누가인지는 몰라도 확인 여부는 보인다

        GameDetailResponse detail = gameQueryService.getDetail(me, t.gameId());
        assertThat(Stream.concat(detail.teamA().stream(), detail.teamB().stream()))
                .filteredOn(p -> p.nickname() != null).singleElement()
                .satisfies(p -> assertThat(p.userId()).isEqualTo(me));
        assertThat(detail.confirmDeadline()).isNotNull();

        fixture.confirm(t.gameId());

        GameSummary revealed = meService.getCurrent(me).game();
        assertThat(Stream.concat(revealed.teamA().stream(), revealed.teamB().stream()))
                .allSatisfy(p -> {
                    assertThat(p.userId()).isNotNull();
                    assertThat(p.nickname()).startsWith("매칭");
                    assertThat(p.grade()).isEqualTo(Grade.C);
                    assertThat(p.teamConfirmed()).isTrue();
                });
        assertThat(revealed.confirmDeadline()).isNull();
    }

    @Test
    void 확인_전에_빠지면_팀_해산_나는_휴식_나머지는_원래_순번으로_다시_대기() {
        Team4 t = confirmingTeam(1);
        Long leaver = t.users().get(0);
        List<Long> stayers = t.users().subList(1, 4);
        Map<Long, Instant> enqueuedBefore = stayers.stream()
                .collect(Collectors.toMap(Function.identity(), u -> latestEntry(u).getEnqueuedAt()));
        teamService.confirm(stayers.get(0), t.gameId());

        teamService.leave(leaver, t.gameId());

        assertThat(game(t.gameId()).getStatus()).isEqualTo(GameStatus.CANCELLED);
        assertThat(player(t.gameId(), leaver).getLeftReason()).isEqualTo(LeaveReason.DECLINED);
        assertThat(status(leaver)).isEqualTo(CheckInStatus.RESTING);
        assertThat(latestEntry(leaver).getStatus()).isEqualTo(QueueEntryStatus.CANCELLED);
        assertThat(stayers).allSatisfy(u -> {
            assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED);
            assertThat(latestEntry(u).getStatus()).isEqualTo(QueueEntryStatus.WAITING);
            assertThat(latestEntry(u).getEnqueuedAt()).isEqualTo(enqueuedBefore.get(u));
            assertThat(player(t.gameId(), u).getLeftReason()).isNull();
        });
        assertThat(pushes(PushType.GAME_CANCELLED)).singleElement().satisfies(e -> {
            assertThat(e.body()).isEqualTo("참가자 한 명이 빠져서 다시 팀을 찾을게요");
            assertThat(e.userIds()).containsExactlyInAnyOrderElementsOf(stayers);
        });
        assertThat(events.stream(MatchingRequestedEvent.class)).isNotEmpty();
        // 해산된 게임은 확인할 수 없다
        assertError(() -> teamService.confirm(stayers.get(1), t.gameId()), ErrorCode.INVALID_GAME_STATUS);
    }

    @Test
    void 코트_대기_중에_팀에서_빠지면_LEFT로_기록하고_해산_게임이_시작되면_빠질_수_없다() {
        Long gymId = fixture.gym(1);
        List<Long> playing = queued(gymId, 4);
        fixture.matchAndConfirm(gymId);
        List<Long> waiting = queued(gymId, 4);
        fixture.matchAndConfirm(gymId);
        Long waitingGame = gameOf(waiting.get(0));
        assertThat(game(waitingGame).getStatus()).isEqualTo(GameStatus.WAITING_COURT);

        teamService.leave(waiting.get(0), waitingGame);

        assertThat(game(waitingGame).getStatus()).isEqualTo(GameStatus.CANCELLED);
        assertThat(player(waitingGame, waiting.get(0)).getLeftReason()).isEqualTo(LeaveReason.LEFT);
        assertThat(status(waiting.get(0))).isEqualTo(CheckInStatus.RESTING);
        assertThat(waiting.subList(1, 4)).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED));

        assertError(() -> teamService.leave(playing.get(0), gameOf(playing.get(0))), ErrorCode.INVALID_GAME_STATUS);
    }

    @Test
    void 확인_시간이_지나면_확인_안_한_사람은_대기에서_제외되고_확인한_사람은_다시_대기() {
        Team4 t = confirmingTeam(1);
        Instant deadline = game(t.gameId()).getMatchedAt().plusSeconds(180);
        List<Long> confirmed = t.users().subList(0, 2);
        List<Long> late = t.users().subList(2, 4);
        confirmed.forEach(u -> teamService.confirm(u, t.gameId()));

        assertError(() -> teamService.confirm(late.get(0), t.gameId(), deadline.plusSeconds(1)),
                ErrorCode.CONFIRM_TIME_OVER);
        teamService.expire(t.gameId(), deadline);                  // 아직 마감 시각 (지나지 않음)
        assertThat(game(t.gameId()).getStatus()).isEqualTo(GameStatus.CONFIRMING);
        assertThat(teamService.findExpired(deadline.plusSeconds(1))).contains(t.gameId());

        teamService.expire(t.gameId(), deadline.plusSeconds(1));

        assertThat(game(t.gameId()).getStatus()).isEqualTo(GameStatus.CANCELLED);
        assertThat(late).allSatisfy(u -> {
            assertThat(status(u)).isEqualTo(CheckInStatus.RESTING);
            assertThat(latestEntry(u).getStatus()).isEqualTo(QueueEntryStatus.CANCELLED);
            assertThat(player(t.gameId(), u).getLeftReason()).isEqualTo(LeaveReason.TIMEOUT);
        });
        assertThat(confirmed).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED));
        assertThat(pushes(PushType.MATCH_CANCELLED)).singleElement().satisfies(e -> {
            assertThat(e.body()).isEqualTo("3분 안에 확인하지 않아 매칭이 취소됐어요");
            assertThat(e.userIds()).containsExactlyInAnyOrderElementsOf(late);
        });
        assertThat(pushes(PushType.GAME_CANCELLED)).singleElement()
                .satisfies(e -> assertThat(e.userIds()).containsExactlyInAnyOrderElementsOf(confirmed));
        assertThat(teamService.findExpired(deadline.plusSeconds(1))).doesNotContain(t.gameId());
    }

    @Test
    void 확인_중에_체크아웃하면_CHECKED_OUT으로_기록하고_해산() {
        Team4 t = confirmingTeam(1);
        Long leaver = t.users().get(3);

        checkInService.checkOut(leaver);

        assertThat(game(t.gameId()).getStatus()).isEqualTo(GameStatus.CANCELLED);
        assertThat(player(t.gameId(), leaver).getLeftReason()).isEqualTo(LeaveReason.CHECKED_OUT);
        assertThat(t.users().subList(0, 3)).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED));
    }
}
