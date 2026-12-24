package io.github.leejeongwoo1.badminton.push;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PushTokenService {

    private final PushTokenRepository pushTokenRepository;
    private final Clock clock;

    /** 앱 실행 시마다 호출. 이 폰의 토큰이 다른 계정에 있으면 이 계정으로 옮긴다 */
    @Transactional
    public void register(Long userId, String token) {
        pushTokenRepository.deleteTokenOfOthers(token, userId);
        pushTokenRepository.upsert(userId, token, clock.instant());
    }

    /** 로그아웃: 이 기기로 더 이상 보내지 않음 */
    @Transactional
    public void remove(Long userId) {
        pushTokenRepository.deleteByUserId(userId);
    }
}
