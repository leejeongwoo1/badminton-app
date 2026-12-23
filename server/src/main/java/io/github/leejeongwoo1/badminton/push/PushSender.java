package io.github.leejeongwoo1.badminton.push;

/** 실제 발송 방법 (FCM / 로그만). PushConfig에서 설정에 따라 하나를 고른다 */
public interface PushSender {

    /**
     * @throws InvalidPushTokenException 토큰이 더 이상 유효하지 않음 (앱 삭제 등) → 호출한 쪽이 토큰을 지운다
     */
    void send(String token, PushMessage message);

    class InvalidPushTokenException extends RuntimeException {
        public InvalidPushTokenException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
