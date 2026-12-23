package io.github.leejeongwoo1.badminton.queue;

import static io.github.leejeongwoo1.badminton.game.GameMode.ANY;
import static io.github.leejeongwoo1.badminton.game.GameMode.MEN_DOUBLES;
import static io.github.leejeongwoo1.badminton.game.GameMode.WOMEN_DOUBLES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.matching.MatchingTestFixture;
import io.github.leejeongwoo1.badminton.queue.dto.QueueEntryResponse;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Import(MatchingTestFixture.class)
class QueueServiceTest {

    @Autowired QueueService queueService;
    @Autowired CheckInService checkInService;
    @Autowired CheckInRepository checkInRepository;
    @Autowired QueueEntryRepository queueEntryRepository;
    @Autowired MatchingTestFixture fixture;

    Long gymId;
    Long man;

    @BeforeEach
    void setUp() {
        gymId = fixture.gym(1);
        man = fixture.checkedIn(gymId, Gender.MALE, Grade.C);
    }

    @Test
    void 매칭을_시작하면_대기_상태가_된다() {
        QueueEntryResponse response = queueService.enqueue(man, new QueueRequest(List.of(MEN_DOUBLES, ANY)));

        assertThat(response.status()).isEqualTo(QueueEntryStatus.WAITING);
        assertThat(checkInService.getCurrent(man).status()).isEqualTo(CheckInStatus.QUEUED);
        assertThat(queueEntryRepository.findById(response.queueEntryId()).orElseThrow().getModes())
                .containsExactlyInAnyOrder(MEN_DOUBLES, ANY);
    }

    @Test
    void 모드가_비어_있으면_EMPTY_MODES() {
        assertError(() -> queueService.enqueue(man, new QueueRequest(List.of())), ErrorCode.EMPTY_MODES);
        assertError(() -> queueService.enqueue(man, new QueueRequest(null)), ErrorCode.EMPTY_MODES);
        assertError(() -> queueService.enqueue(man, new QueueRequest(Arrays.asList(null, null))), ErrorCode.EMPTY_MODES);
    }

    @Test
    void 성별과_맞지_않는_모드면_INVALID_MODE_FOR_GENDER() {
        assertError(() -> queueService.enqueue(man, new QueueRequest(List.of(WOMEN_DOUBLES, ANY))),
                ErrorCode.INVALID_MODE_FOR_GENDER);
    }

    @Test
    void 체크인하지_않았으면_NOT_CHECKED_IN() {
        Long outsider = fixture.user(Gender.FEMALE, Grade.D);

        assertError(() -> queueService.enqueue(outsider, new QueueRequest(List.of(ANY))), ErrorCode.NOT_CHECKED_IN);
    }

    @Test
    void 이미_대기_중이면_NOT_RESTING() {
        queueService.enqueue(man, new QueueRequest(List.of(ANY)));

        assertError(() -> queueService.enqueue(man, new QueueRequest(List.of(ANY))), ErrorCode.NOT_RESTING);
    }

    @Test
    void 결과_입력_중이면_RESULT_PENDING() {
        Long checkInId = checkInService.getCurrent(man).checkInId();
        checkInRepository.changeStatus(List.of(checkInId), CheckInStatus.RESTING, CheckInStatus.AWAITING_RESULT);

        assertError(() -> queueService.enqueue(man, new QueueRequest(List.of(ANY))), ErrorCode.RESULT_PENDING);
    }

    @Test
    void 매칭_취소하면_휴식으로_돌아가고_다시_취소하면_NOT_QUEUED() {
        queueService.enqueue(man, new QueueRequest(List.of(ANY)));

        queueService.cancel(man);

        assertThat(checkInService.getCurrent(man).status()).isEqualTo(CheckInStatus.RESTING);
        assertError(() -> queueService.cancel(man), ErrorCode.NOT_QUEUED);
        // 취소 후 다시 매칭 시작 가능
        assertThat(queueService.enqueue(man, new QueueRequest(List.of(ANY))).status()).isEqualTo(QueueEntryStatus.WAITING);
    }

    @Test
    void 대기_중에_체크아웃하면_대기열에서도_빠진다() {
        Long entryId = queueService.enqueue(man, new QueueRequest(List.of(ANY))).queueEntryId();

        checkInService.checkOut(man);

        assertThat(queueEntryRepository.findById(entryId).orElseThrow().getStatus())
                .isEqualTo(QueueEntryStatus.CANCELLED);
        assertError(() -> checkInService.getCurrent(man), ErrorCode.NOT_CHECKED_IN);
    }

    @Test
    void 대기_중_90분_활동이_없으면_자동_체크아웃_대상() {
        queueService.enqueue(man, new QueueRequest(List.of(ANY)));

        assertThat(checkInService.findInactiveQueuedUserIds(Instant.now().plus(Duration.ofMinutes(91)))).contains(man);
        assertThat(checkInService.findInactiveQueuedUserIds(Instant.now().plus(Duration.ofMinutes(89)))).doesNotContain(man);
    }

    private static void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(code);
    }
}
