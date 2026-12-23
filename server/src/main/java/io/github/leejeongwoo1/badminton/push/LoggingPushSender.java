package io.github.leejeongwoo1.badminton.push;

import lombok.extern.slf4j.Slf4j;

/** FCM 키가 없을 때(로컬 개발): 보내지 않고 로그만 남긴다 */
@Slf4j
public class LoggingPushSender implements PushSender {

    @Override
    public void send(String token, PushMessage message) {
        log.info("[푸시 미발송: FCM 키 없음] {} | {} | {} | token={}…", message.title(), message.body(), message.data(),
                token.substring(0, Math.min(8, token.length())));
    }
}
