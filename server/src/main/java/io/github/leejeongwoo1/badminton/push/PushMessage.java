package io.github.leejeongwoo1.badminton.push;

import java.util.Map;

/** 기기 하나로 보낼 메시지. data는 앱이 읽는 값 (type, gameId) */
public record PushMessage(String title, String body, Map<String, String> data) {
}
