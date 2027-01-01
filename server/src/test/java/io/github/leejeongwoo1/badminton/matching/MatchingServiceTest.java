package io.github.leejeongwoo1.badminton.matching;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.CourtStatus;
import io.github.leejeongwoo1.badminton.queue.QueueEntry;
import io.github.leejeongwoo1.badminton.queue.QueueEntryRepository;
import io.github.leejeongwoo1.badminton.queue.QueueEntryStatus;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

/** 실제 DB로 매칭 → 팀 확인 → 코트 배정 → 게임 시작, 코트 대기, 팀 해산 확인 (확인 단계 자체는 TeamServiceTest) */
@SpringBootTest
@Transactional
@Import(MatchingTestFixture.class)
class MatchingServiceTest {

    @Autowired MatchingService matchingService;
    @Autowired QueueService queueService;
    @Autowired CheckInService checkInService;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired GameRepository gameRepository;
    @Autowired GamePlayerRepository gamePlayerRepository;
    @Autowired CourtRepository courtRepository;
    @Autowired MatchingTestFixture fixture;

    /** 체크인 + 매칭 시작(성별 무관)한 사용자 n명 */
    List<Long> queued(Long gymId, int n) {
        List<Long> users = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Long userId = fixture.checkedIn(gymId, i % 2 == 0 ? Gender.MALE : Gender.FEMALE, Grade.C);
            queueService.enqueue(userId, new QueueRequest(List.of(ANY)));
            users.add(userId);
        }
        return users;
    }

    CheckInStatus status(Long userId) {
        return checkInService.getCurrent(userId).status();
    }

    QueueEntry latestEntry(Long userId, QueueEntryStatus status) {
        Long checkInId = checkInService.getCurrent(userId).checkInId();
        return queueEntryRepository.findFirstByCheckInIdAndStatusOrderByIdDesc(checkInId, status).orElseThrow();
    }

    @Test
    void 매칭되면_팀_확인_중이고_4명이_확인하면_빈_코트에서_바로_게임이_시작된다() {
        Long gymId = fixture.gym(2);
        List<Long> users = queued(gymId, 4);

        assertThat(matchingService.run(gymId)).isEqualTo(1);

        Long gameId = latestEntry(users.get(0), QueueEntryStatus.MATCHED).getGameId();
        Game confirming = gameRepository.findById(gameId).orElseThrow();
        assertThat(confirming.getStatus()).isEqualTo(GameStatus.CONFIRMING);
        assertThat(confirming.getCourtId()).isNull();
        assertThat(users).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.MATCHED));

        fixture.confirm(gameId);

        Game game = gameRepository.findById(gameId).orElseThrow();
        assertThat(game.getStatus()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.getTeamConfirmedAt()).isNotNull();
        assertThat(game.getStartedAt()).isNotNull();
        assertThat(courtRepository.findById(game.getCourtId()).orElseThrow().getStatus()).isEqualTo(CourtStatus.IN_USE);
        assertThat(courtRepository.findById(game.getCourtId()).orElseThrow().getCourtNumber()).isEqualTo(1);
        assertThat(users).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.PLAYING));
        assertThat(gamePlayerRepository.findByGameId(game.getId())).hasSize(4);
    }

    @Test
    void 대기자가_3명이면_매칭되지_않는다() {
        Long gymId = fixture.gym(1);
        List<Long> users = queued(gymId, 3);

        assertThat(matchingService.run(gymId)).isZero();
        assertThat(users).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED));
    }

    @Test
    void 빈_코트가_없으면_확인을_마친_팀은_코트를_기다린다() {
        Long gymId = fixture.gym(1);
        List<Long> users = queued(gymId, 8);

        assertThat(fixture.matchAndConfirm(gymId)).isEqualTo(2);

        Map<CheckInStatus, Long> counts = users.stream()
                .collect(Collectors.groupingBy(this::status, Collectors.counting()));
        assertThat(counts).containsEntry(CheckInStatus.PLAYING, 4L).containsEntry(CheckInStatus.MATCHED, 4L);
        assertThat(gameRepository.findByGymIdAndStatusOrderByMatchedAtAscIdAsc(gymId, GameStatus.WAITING_COURT))
                .hasSize(1)
                .allSatisfy(g -> assertThat(g.getCourtId()).isNull());
    }

    @Test
    void 코트_대기_중_한_명이_나가면_게임이_해체되고_나머지는_원래_순번으로_다시_대기() {
        Long gymId = fixture.gym(1);
        List<Long> users = queued(gymId, 8);
        fixture.matchAndConfirm(gymId);
        List<Long> waitingCourt = users.stream().filter(u -> status(u) == CheckInStatus.MATCHED).toList();
        Long leaver = waitingCourt.get(0);
        List<Long> stayers = waitingCourt.subList(1, 4);
        Map<Long, java.time.Instant> enqueuedBefore = stayers.stream()
                .collect(Collectors.toMap(Function.identity(), u -> latestEntry(u, QueueEntryStatus.MATCHED).getEnqueuedAt()));
        Long gameId = latestEntry(leaver, QueueEntryStatus.MATCHED).getGameId();

        checkInService.checkOut(leaver);

        assertThat(gameRepository.findById(gameId).orElseThrow().getStatus()).isEqualTo(GameStatus.CANCELLED);
        assertThat(stayers).allSatisfy(u -> {
            assertThat(status(u)).isEqualTo(CheckInStatus.QUEUED);
            QueueEntry entry = latestEntry(u, QueueEntryStatus.WAITING);
            assertThat(entry.getGameId()).isNull();
            assertThat(entry.getEnqueuedAt()).isEqualTo(enqueuedBefore.get(u));
        });

        // 한 명이 새로 들어오면 남은 3명과 다시 매칭 (다시 팀 확인부터)
        Long newcomer = queued(gymId, 1).get(0);
        assertThat(matchingService.run(gymId)).isEqualTo(1);
        assertThat(status(newcomer)).isEqualTo(CheckInStatus.MATCHED);
        assertThat(stayers).allSatisfy(u -> assertThat(status(u)).isEqualTo(CheckInStatus.MATCHED));
    }

    @Test
    void 게임_중에는_체크아웃할_수_없다() {
        Long gymId = fixture.gym(1);
        List<Long> users = queued(gymId, 4);
        fixture.matchAndConfirm(gymId);

        assertThatThrownBy(() -> checkInService.checkOut(users.get(0)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANNOT_CHECK_OUT);
    }

    @Test
    void 매칭된_뒤에_취소하면_ALREADY_MATCHED() {
        Long gymId = fixture.gym(1);
        List<Long> users = queued(gymId, 4);
        matchingService.run(gymId);

        assertThatThrownBy(() -> queueService.cancel(users.get(0)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.ALREADY_MATCHED);
    }
}
