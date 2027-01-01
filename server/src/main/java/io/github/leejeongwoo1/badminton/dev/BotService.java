package io.github.leejeongwoo1.badminton.dev;

import io.github.leejeongwoo1.badminton.checkin.CheckIn;
import io.github.leejeongwoo1.badminton.checkin.CheckInRepository;
import io.github.leejeongwoo1.badminton.checkin.CheckInService;
import io.github.leejeongwoo1.badminton.dev.dto.BotCreateRequest;
import io.github.leejeongwoo1.badminton.dev.dto.BotCreateResponse;
import io.github.leejeongwoo1.badminton.dev.dto.BotRemoveResponse;
import io.github.leejeongwoo1.badminton.dev.dto.BotResponse;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.GymRepository;
import io.github.leejeongwoo1.badminton.queue.QueueService;
import io.github.leejeongwoo1.badminton.queue.dto.QueueRequest;
import io.github.leejeongwoo1.badminton.user.BotAccounts;
import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 개발용 봇 만들기·내보내기 (local 프로필에서만 빈이 생긴다) */
@Slf4j
@Profile("local")
@Service
@RequiredArgsConstructor
public class BotService {

    /** 로그인할 수 없는 비밀번호 해시 (BCrypt 형식이 아니라 어떤 비밀번호와도 맞지 않음) */
    private static final String NO_LOGIN = "!bot-cannot-login";

    private final UserRepository userRepository;
    private final GymRepository gymRepository;
    private final CheckInRepository checkInRepository;
    private final CheckInService checkInService;
    private final QueueService queueService;
    private final BotRegistry registry;
    private final JdbcClient jdbc;
    private final Clock clock;

    /** 봇 N명: 가입 → 체크인(GPS·운영 시간 검사 생략) → 매칭 대기 */
    @Transactional
    public BotCreateResponse create(Long gymId, BotCreateRequest request) {
        if (!gymRepository.existsById(gymId)) {
            throw new BusinessException(ErrorCode.GYM_NOT_FOUND);
        }
        if (request.modes() != null && request.modes().isEmpty()) {
            throw new BusinessException(ErrorCode.EMPTY_MODES);
        }
        BotResultMode resultMode = request.resultMode() == null ? BotResultMode.AGREE : request.resultMode();

        List<BotResponse> bots = new ArrayList<>();
        for (int i = 0; i < request.count(); i++) {
            Gender gender = request.gender() != null ? request.gender() : randomGender(request.modes());
            Set<GameMode> modes = request.modes() == null
                    ? BotRegistry.modesFor(gender)
                    : EnumSet.copyOf(request.modes());
            Grade grade = request.grade() != null ? request.grade() : random(Grade.values());

            String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            User bot = userRepository.save(
                    User.create("bot-" + tag + BotAccounts.EMAIL_DOMAIN, NO_LOGIN, "봇" + tag, gender, grade,
                            randomBirthYear()));
            checkInRepository.saveAndFlush(CheckIn.create(bot.getId(), gymId, clock.instant()));
            // 모드가 성별과 안 맞으면 여기서 INVALID_MODE_FOR_GENDER → 전체 롤백
            queueService.enqueue(bot.getId(), new QueueRequest(List.copyOf(modes)));
            registry.put(bot.getId(), new BotRegistry.Settings(modes, resultMode));

            bots.add(new BotResponse(bot.getId(), bot.getNickname(), gender, grade, bot.getMmr(), modes, resultMode));
        }
        log.info("봇 {}명 추가 gymId={} resultMode={}", bots.size(), gymId, resultMode);
        return new BotCreateResponse(bots);
    }

    /** 그 체육관의 봇을 모두 체크아웃. 게임 중이라 못 나가는 봇은 건너뛴다 (봇마다 따로 처리) */
    public BotRemoveResponse removeAll(Long gymId) {
        if (!gymRepository.existsById(gymId)) {
            throw new BusinessException(ErrorCode.GYM_NOT_FOUND);
        }
        List<Long> botIds = jdbc.sql("""
                        select c.user_id from check_ins c join users u on u.id = c.user_id
                        where c.gym_id = :gymId and c.checked_out_at is null and u.email like :bot
                        """)
                .param("gymId", gymId)
                .param("bot", BotAccounts.EMAIL_LIKE)
                .query(Long.class)
                .list();
        int checkedOut = 0;
        for (Long botId : botIds) {
            try {
                checkInService.checkOut(botId);
                checkedOut++;
            } catch (BusinessException e) {
                log.info("봇 체크아웃 건너뜀 userId={} ({})", botId, e.getErrorCode());
            }
        }
        return new BotRemoveResponse(checkedOut, botIds.size() - checkedOut);
    }

    /** 고른 모드를 모두 쓸 수 있는 성별 중 무작위 */
    private static Gender randomGender(List<GameMode> modes) {
        Gender[] candidates = Arrays.stream(Gender.values())
                .filter(gender -> modes == null || modes.stream().allMatch(mode -> mode.allows(gender)))
                .toArray(Gender[]::new);
        if (candidates.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_MODE_FOR_GENDER);
        }
        return random(candidates);
    }

    /** 20~49세 (주 연령대 화면 확인용) */
    private int randomBirthYear() {
        return java.time.Year.now(clock).getValue() - ThreadLocalRandom.current().nextInt(20, 50);
    }

    private static <T> T random(T[] values) {
        return values[ThreadLocalRandom.current().nextInt(values.length)];
    }
}
