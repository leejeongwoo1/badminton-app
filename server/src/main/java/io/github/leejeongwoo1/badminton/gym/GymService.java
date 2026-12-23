package io.github.leejeongwoo1.badminton.gym;

import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateRequest;
import io.github.leejeongwoo1.badminton.gym.dto.GymCreateResponse;
import io.github.leejeongwoo1.badminton.gym.dto.GymDetailResponse;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GymService {

    /** 중복 확인 범위: 위도·경도 ±0.0005도 (약 50m) */
    private static final BigDecimal DUPLICATE_RANGE = new BigDecimal("0.0005");

    private final GymRepository gymRepository;
    private final CourtRepository courtRepository;
    private final GymManagerRepository gymManagerRepository;
    private final UserRepository userRepository;

    /** 체육관 등록 */
    @Transactional
    public GymCreateResponse register(Long userId, GymCreateRequest request) {
        // 1. 등록하는 사용자가 실제로 있는지 확인
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        // 2. 반경 약 50m 안에 이미 등록된 체육관이 있는지 확인
        boolean duplicated = gymRepository.existsByLatitudeBetweenAndLongitudeBetween(
                request.latitude().subtract(DUPLICATE_RANGE),
                request.latitude().add(DUPLICATE_RANGE),
                request.longitude().subtract(DUPLICATE_RANGE),
                request.longitude().add(DUPLICATE_RANGE)
        );
        if (duplicated) {
            throw new BusinessException(ErrorCode.DUPLICATE_GYM);
        }

        // 3. 체육관 저장
        Gym gym = gymRepository.save(Gym.create(
                request.name(), request.address(),
                request.latitude(), request.longitude(),
                request.authRadiusM(), request.openTime(), request.closeTime(),
                userId
        ));

        // 4. 등록한 사람을 관리자로 저장
        gymManagerRepository.save(GymManager.create(userId, gym.getId()));

        // 5. 코트를 1번부터 courtCount번까지 만든다
        for (int number = 1; number <= request.courtCount(); number++) {
            courtRepository.save(Court.create(gym, number));
        }

        return GymCreateResponse.of(gym, request.courtCount());
    }

    /** 체육관 조회 */
    @Transactional(readOnly = true)
    public GymDetailResponse getGym(Long gymId) {
        Gym gym = gymRepository.findById(gymId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GYM_NOT_FOUND));
        List<Court> courts = courtRepository.findByGymIdOrderByCourtNumber(gymId);
        return GymDetailResponse.from(gym, courts);
    }
}