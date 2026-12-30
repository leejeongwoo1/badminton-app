package io.github.leejeongwoo1.badminton.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.leejeongwoo1.badminton.user.Gender;
import io.github.leejeongwoo1.badminton.user.Grade;
import io.github.leejeongwoo1.badminton.user.User;
import io.github.leejeongwoo1.badminton.user.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 실제 발송기 대신 가짜(PushSender mock)를 넣어, 누구에게 어떤 메시지가 가는지 확인 */
@SpringBootTest
@Transactional
class PushNotifierTest {

    @MockitoBean PushSender pushSender;
    @Autowired PushNotifier pushNotifier;
    @Autowired PushTokenService pushTokenService;
    @Autowired PushTokenRepository pushTokenRepository;
    @Autowired UserRepository userRepository;

    Long user() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.create("notify-" + s + "@test.com", "hash", "알림" + s, Gender.MALE, Grade.C, 1995))
                .getId();
    }

    @Test
    void 토큰이_있는_사람에게만_제목_본문_데이터를_보낸다() {
        Long withToken = user();
        Long withoutToken = user();
        String token = "fcm-test-" + UUID.randomUUID();
        pushTokenService.register(withToken, token);

        pushNotifier.send(PushEvent.of(List.of(withToken, withoutToken), PushType.COURT_ASSIGNED,
                "2번 코트에서 바로 게임 시작!", 301L));

        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender).send(eq(token), message.capture());
        assertThat(message.getValue().title()).isEqualTo("게임 시작");
        assertThat(message.getValue().body()).isEqualTo("2번 코트에서 바로 게임 시작!");
        assertThat(message.getValue().data()).isEqualTo(Map.of("type", "COURT_ASSIGNED", "gameId", "301"));
    }

    @Test
    void FCM이_무효라고_한_토큰은_지운다() {
        Long userId = user();
        String token = "fcm-test-" + UUID.randomUUID();
        pushTokenService.register(userId, token);
        doThrow(new PushSender.InvalidPushTokenException("UNREGISTERED", null)).when(pushSender).send(eq(token), any());

        pushNotifier.send(PushEvent.of(List.of(userId), PushType.AUTO_CHECKED_OUT, "체크아웃", null));

        assertThat(pushTokenRepository.findById(userId)).isEmpty();
    }

    @Test
    void 받을_사람이_토큰이_없으면_보내지_않는다() {
        pushNotifier.send(PushEvent.of(List.of(user()), PushType.SCORE_REQUEST, "점수", 1L));

        verify(pushSender, never()).send(any(), any());
    }
}
