package io.github.leejeongwoo1.badminton.push;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.Aps;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;

/** Firebase Cloud Messaging으로 실제 발송 (안드로이드 + iOS) */
public class FcmPushSender implements PushSender {

    private final FirebaseMessaging messaging;

    public FcmPushSender(FirebaseApp app) {
        this.messaging = FirebaseMessaging.getInstance(app);
    }

    /**
     * 받는 기기는 FCM 설치 ID(FID)로 지정한다. 앱은 firebase_messaging의 register()/onRegistered로 FID를 받아
     * PUT /users/me/push-token(fcmToken 필드)으로 올린다. 예전 등록 토큰(setToken)은 deprecated.
     */
    @Override
    public void send(String token, PushMessage message) {
        Message fcmMessage = Message.builder()
                .setFid(token)
                .setNotification(Notification.builder().setTitle(message.title()).setBody(message.body()).build())
                .putAllData(message.data())
                // 게임 시작 같은 알림은 바로 떠야 하므로 높은 우선순위 + 소리
                .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
                .setApnsConfig(ApnsConfig.builder().setAps(Aps.builder().setSound("default").build()).build())
                .build();
        try {
            messaging.send(fcmMessage);
        } catch (FirebaseMessagingException e) {
            MessagingErrorCode code = e.getMessagingErrorCode();
            if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) {
                throw new InvalidPushTokenException("FCM 토큰 무효: " + code, e);
            }
            throw new IllegalStateException("FCM 발송 실패: " + code, e);
        }
    }
}
