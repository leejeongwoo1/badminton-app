package io.github.leejeongwoo1.badminton.push;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** PushEvent를 받아 커밋 후 비동기로 발송. 한 명이 실패해도 나머지에게는 보낸다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PushNotifier {

    private final PushTokenRepository pushTokenRepository;
    private final PushSender pushSender;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPush(PushEvent event) {
        send(event);
    }

    /** 실제 발송 (테스트에서 직접 부름) */
    public void send(PushEvent event) {
        Map<String, String> data = new HashMap<>();
        data.put("type", event.type().name());
        if (event.gameId() != null) {
            data.put("gameId", String.valueOf(event.gameId()));
        }
        PushMessage message = new PushMessage(event.type().getTitle(), event.body(), Map.copyOf(data));

        List<PushToken> tokens = pushTokenRepository.findByUserIdIn(event.userIds());
        for (PushToken token : tokens) {
            try {
                pushSender.send(token.getToken(), message);
            } catch (PushSender.InvalidPushTokenException e) {
                pushTokenRepository.deleteByToken(token.getToken());
                log.info("무효 토큰 삭제 userId={}", token.getUserId());
            } catch (RuntimeException e) {
                log.warn("푸시 발송 실패 userId={} type={}", token.getUserId(), event.type(), e);
            }
        }
    }
}
