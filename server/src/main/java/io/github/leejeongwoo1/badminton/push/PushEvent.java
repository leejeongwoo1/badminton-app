package io.github.leejeongwoo1.badminton.push;

import java.util.Collection;
import java.util.List;

/**
 * "이 사람들에게 이 푸시를 보내 달라". 상태를 바꾼 트랜잭션 안에서 발행하고,
 * 커밋된 뒤에만 PushNotifier가 비동기로 보낸다 (롤백되면 안 보냄, 요청 응답을 늦추지 않음).
 * gameId는 앱이 화면을 고를 때 쓰는 참고값 (없으면 null). 앱은 받으면 GET /me/current로 다시 조회한다.
 */
public record PushEvent(List<Long> userIds, PushType type, String body, Long gameId) {

    public static PushEvent of(Collection<Long> userIds, PushType type, String body, Long gameId) {
        return new PushEvent(List.copyOf(userIds), type, body, gameId);
    }
}
