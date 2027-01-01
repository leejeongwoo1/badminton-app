package io.github.leejeongwoo1.badminton.me;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static io.github.leejeongwoo1.badminton.game.GameMode.MEN_DOUBLES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.GameQueryService;
import io.github.leejeongwoo1.badminton.game.GameResultService;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.dto.GameDetailResponse;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import io.github.leejeongwoo1.badminton.game.GamePlayer;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameResult;
import io.github.leejeongwoo1.badminton.game.Team;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.matching.MatchingService;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.me.dto.MeCurrentResponse;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.UserService;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Import(MatchingTestFixture.class)
class MeServiceTest {

    @Autowired MeService meService;
    @Autowired GameQueryService gameQueryService;
    @Autowired GameResultService gameResultService;
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired QueueService queueService;
    @Autowired MatchingService matchingService;
    @Autowired MatchingTestFixture fixture;
    @Autowired UserService userService;

    Long gymId;

    @BeforeEach
    void setUp() {
        gymId = fixture.gym(1);
    }

    List<Long> queuedMen(int n) {
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Long userId = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
            queueService.enqueue(userId, new QueueRequest(List.of(ANY, MEN_DOUBLES)));
            users.add(userId);
        }
        return users;
    }

    @Test
    void 체크인하지_않았으면_모두_null() {
        Long userId = fixture.user(Gender.FEMALE, Grade.B);

        assertThat(meService.getCurrent(userId)).isEqualTo(MeCurrentResponse.NONE);
    }

    @Test
    void 휴식_중이면_체크인_정보만() {
        Long userId = fixture.checkedIn(gymId, Gender.MALE, Grade.C);

        MeCurrentResponse me = meService.getCurrent(userId);

        assertThat(me.checkIn().gymId()).isEqualTo(gymId);
        assertThat(me.checkIn().gymName()).isEqualTo("매칭테스트체육관");
        assertThat(me.checkIn().status()).isEqualTo(CheckInStatus.RESTING);
        assertThat(me.queue()).isNull();
        assertThat(me.game()).isNull();
        assertThat(me.pendingResultGameId()).isNull();
        assertThat(me.lastGame()).isNull();
    }

    @Test
    void 매칭_대기_중이면_대기열_정보() {
        Long userId = queuedMen(1).get(0);

        MeCurrentResponse me = meService.getCurrent(userId);

        assertThat(me.checkIn().status()).isEqualTo(CheckInStatus.QUEUED);
        assertThat(me.queue().modes()).containsExactly(MEN_DOUBLES, ANY);   // 모드 선언 순서로 정렬
        assertThat(me.queue().enqueuedAt()).isNotNull();
        assertThat(me.game()).isNull();
    }

    @Test
    void 게임_중이면_코트와_팀_정보_코트_대기면_코트_없음() {
        List<Long> users = queuedMen(8);   // 코트 1개 → 게임 1개 진행, 1개 코트 대기
        fixture.matchAndConfirm(gymId);

        List<MeCurrentResponse> all = users.stream().map(meService::getCurrent).toList();
        MeCurrentResponse playing = all.stream()
                .filter(m -> m.checkIn().status() == CheckInStatus.PLAYING).findFirst().orElseThrow();
        MeCurrentResponse waiting = all.stream()
                .filter(m -> m.checkIn().status() == CheckInStatus.MATCHED).findFirst().orElseThrow();

        assertThat(playing.game().status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(playing.game().courtNumber()).isEqualTo(1);
        assertThat(playing.game().startedAt()).isNotNull();
        assertThat(playing.game().teamA()).hasSize(2);
        assertThat(playing.game().teamB()).hasSize(2);
        assertThat(playing.game().teamA()).extracting(GameSummary.Player::nickname).allMatch(n -> n.startsWith("매칭"));
        assertThat(playing.queue()).isNull();

        assertThat(waiting.game().status()).isEqualTo(GameStatus.WAITING_COURT);
        assertThat(waiting.game().courtNumber()).isNull();
        assertThat(waiting.game().startedAt()).isNull();
    }

    /** winner 팀이 이겼다고 고른다 */
    void report(Long userId, Long gameId, Team winner) {
        Team team = gamePlayerRepository.findByGameId(gameId).stream()
                .filter(p -> p.getUserId().equals(userId)).findFirst().map(GamePlayer::getTeam).orElseThrow();
        gameResultService.report(userId, gameId, new ResultRequest(
                team == winner ? GameResult.WIN : GameResult.LOSS));
    }

    @Test
    void 게임이_끝나면_모두_휴식_안_고른_사람에게만_고를_게임_번호() {
        List<Long> users = queuedMen(4);
        fixture.matchAndConfirm(gymId);
        Long gameId = meService.getCurrent(users.get(0)).game().gameId();
        Long reporter = users.get(0);
        report(reporter, gameId, Team.A);

        MeCurrentResponse other = meService.getCurrent(users.get(1));
        assertThat(other.checkIn().status()).isEqualTo(CheckInStatus.RESTING);
        assertThat(other.game()).isNull();
        assertThat(other.pendingResultGameId()).isEqualTo(gameId);
        assertThat(other.lastGame()).isEqualTo(new MeCurrentResponse.LastGame(gameId, GameStatus.ENDED));

        MeCurrentResponse mine = meService.getCurrent(reporter);
        assertThat(mine.pendingResultGameId()).isNull();
        assertThat(mine.lastGame()).isEqualTo(new MeCurrentResponse.LastGame(gameId, GameStatus.ENDED));

        // 안 고른 채 다시 매칭해도 고를 게임은 남아 있다
        queueService.enqueue(users.get(1), new QueueRequest(List.of(ANY)));
        assertThat(meService.getCurrent(users.get(1)).pendingResultGameId()).isEqualTo(gameId);
    }

    @Test
    void 마지막_게임은_확정된_뒤에도_남고_진행_중인_게임은_아니다() {
        List<Long> users = queuedMen(4);
        fixture.matchAndConfirm(gymId);
        Long gameId = meService.getCurrent(users.get(0)).game().gameId();
        assertThat(meService.getCurrent(users.get(0)).lastGame()).isNull();   // 진행 중은 끝난 게임이 아니다

        for (Long u : users) {
            report(u, gameId, Team.A);
        }

        MeCurrentResponse me = meService.getCurrent(users.get(0));
        assertThat(me.checkIn().status()).isEqualTo(CheckInStatus.RESTING);
        assertThat(me.pendingResultGameId()).isNull();
        assertThat(me.lastGame()).isEqualTo(new MeCurrentResponse.LastGame(gameId, GameStatus.CONFIRMED));
        assertThat(userService.getMe(users.get(0)).gamesPlayed()).isEqualTo(1);
    }

    @Test
    void 게임_상세는_참가자만_보고_고른_승패는_모두_공개() {
        List<Long> users = queuedMen(4);
        fixture.matchAndConfirm(gymId);
        Long gameId = meService.getCurrent(users.get(0)).game().gameId();
        report(users.get(0), gameId, Team.A);
        report(users.get(1), gameId, Team.A);

        GameDetailResponse detail = gameQueryService.getDetail(users.get(2), gameId);   // 안 고른 참가자도 볼 수 있음

        assertThat(detail.status()).isEqualTo(GameStatus.ENDED);
        assertThat(detail.resultDeadline()).isEqualTo(detail.endedAt().plusSeconds(600));
        assertThat(detail.winnerTeam()).isNull();
        assertThat(Stream.concat(detail.teamA().stream(), detail.teamB().stream()))
                .filteredOn(p -> p.result() != null).extracting(GameDetailResponse.Player::userId)
                .containsExactlyInAnyOrder(users.get(0), users.get(1));

        Long outsider = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
        assertThatThrownBy(() -> gameQueryService.getDetail(outsider, gameId))
                .isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(ErrorCode.NOT_PARTICIPANT);
        assertThatThrownBy(() -> gameQueryService.getDetail(outsider, 999_999_999L))
                .isInstanceOf(BusinessException.class).extracting("errorCode").isEqualTo(ErrorCode.GAME_NOT_FOUND);
    }

    @Test
    void 확정된_게임_상세에는_이긴_팀과_MMR_변화() {
        List<Long> users = queuedMen(4);
        fixture.matchAndConfirm(gymId);
        Long gameId = meService.getCurrent(users.get(0)).game().gameId();
        for (Long u : users) {
            report(u, gameId, Team.B);
        }

        GameDetailResponse detail = gameQueryService.getDetail(users.get(0), gameId);

        assertThat(detail.status()).isEqualTo(GameStatus.CONFIRMED);
        assertThat(detail.winnerTeam()).isEqualTo(Team.B);
        assertThat(detail.resultDeadline()).isNull();
        assertThat(detail.teamA()).allSatisfy(p -> {
            assertThat(p.mmrAfter()).isEqualTo(1184);
            assertThat(p.result()).isEqualTo(GameResult.LOSS);
        });
        assertThat(detail.teamB()).allSatisfy(p -> assertThat(p.mmrAfter()).isEqualTo(1216));
        assertThat(Stream.concat(detail.teamA().stream(), detail.teamB().stream()))
                .allSatisfy(p -> assertThat(p.mmrBefore()).isEqualTo(1200));
    }
}
