package io.github.leejeongwoo1.badminton.push;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * push.fcm.credentials-file(환경 변수 FCM_CREDENTIALS_FILE)이 있으면 FCM으로 실제 발송, 없으면 로그만.
 * 키 파일은 비밀 정보라 저장소에 올리지 않는다 (.gitignore: firebase-adminsdk*.json).
 */
@Slf4j
@Configuration
public class PushConfig {

    @Bean
    public PushSender pushSender(@Value("${push.fcm.credentials-file:}") String credentialsFile) throws IOException {
        if (credentialsFile == null || credentialsFile.isBlank()) {
            log.warn("FCM 키가 설정되지 않아 푸시를 실제로 보내지 않습니다 (FCM_CREDENTIALS_FILE)");
            return new LoggingPushSender();
        }
        try (InputStream in = new FileInputStream(credentialsFile)) {
            GoogleCredentials credentials = GoogleCredentials.fromStream(in);
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(credentials)
                    .build();
            FirebaseApp app = FirebaseApp.getApps().isEmpty()
                    ? FirebaseApp.initializeApp(options)
                    : FirebaseApp.getInstance();
            String projectId = credentials instanceof ServiceAccountCredentials sa ? sa.getProjectId() : null;
            log.info("FCM 푸시 발송 사용 (project={})", projectId);
            return new FcmPushSender(app);
        }
    }
}
