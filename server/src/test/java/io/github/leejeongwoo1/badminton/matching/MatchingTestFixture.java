package io.github.leejeongwoo1.badminton.matching;

import io.github.leejeongwoo1.badminton.game.Game;
import io.github.leejeongwoo1.badminton.game.GamePlayerRepository;
import io.github.leejeongwoo1.badminton.game.GameRepository;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.support.TestGyms;
import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.checkin.dto.CheckInRequest;
import io.github.leejeongwoo1.badminton.gym.Court;
import io.github.leejeongwoo1.badminton.gym.CourtRepository;
import io.github.leejeongwoo1.badminton.gym.Gym;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.test.context.TestComponent;

/** 매칭 테스트용 데이터: 24시간 체육관 + 체크인한 사용자 (이메일·닉네임은 UUID로 겹치지 않게) */
@TestComponent
@RequiredArgsConstructor
public class MatchingTestFixture {

    // 제주 앞바다 좌표 (다른 테스트·수동 데이터와 겹치지 않게)
    public static final CheckInRequest AT_GYM =
            new CheckInRequest(new BigDecimal("33.300000"), new BigDecimal("126.900000"));

    private final UserRepository userRepository;
    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final CheckInService checkInService;
    private final MatchingService matchingService;
    private final TeamService teamService;
    private final GameRepository gameRepository;
    private final GamePlayerRepository gamePlayerRepository;

    public Long gym(int courtCount) {
        Long ownerId = user(Gender.MALE, Grade.C);
        Gym gym = TestGyms.saveApproved(gymRepository, "매칭테스트체육관", "제주",
                AT_GYM.latitude(), AT_GYM.longitude(), 100, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, ownerId);
        for (int n = 1; n <= courtCount; n++) {
            courtRepository.save(Court.create(gym, n));
        }
        return gym.getId();
    }

    public Long user(Gender gender, Grade grade) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.create("match-" + suffix + "@test.com", "hash", "매칭" + suffix, gender, grade, 1995))
                .getId();
    }

    /** 가입 + 체크인한 사용자 */
    public Long checkedIn(Long gymId, Gender gender, Grade grade) {
        Long userId = user(gender, grade);
        checkInService.checkIn(userId, gymId, AT_GYM);
        return userId;
    }

    /**
     * 매칭을 돌리고, 팀 확인 중인 게임마다 4명 모두 "확인했어요"를 누른다 (빈 코트가 있으면 게임 시작).
     * 예전처럼 "매칭 = 코트 대기/게임 시작"을 바로 만들고 싶은 테스트용. 만든 게임 수를 돌려준다.
     */
    public int matchAndConfirm(Long gymId) {
        int created = matchingService.run(gymId);
        confirmAll(gymId);
        return created;
    }

    /** 체육관에서 팀 확인 중인 게임을 먼저 매칭된 순서대로 모두 확인 */
    public void confirmAll(Long gymId) {
        for (Game game : gameRepository.findByGymIdAndStatusOrderByMatchedAtAscIdAsc(gymId, GameStatus.CONFIRMING)) {
            confirm(game.getId());
        }
    }

    /** 한 게임의 4명 모두 확인 */
    public void confirm(Long gameId) {
        gamePlayerRepository.findByGameId(gameId).forEach(p -> teamService.confirm(p.getUserId(), gameId));
    }
}
