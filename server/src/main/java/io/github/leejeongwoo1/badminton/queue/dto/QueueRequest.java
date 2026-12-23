package io.github.leejeongwoo1.badminton.queue.dto;

import io.github.leejeongwoo1.badminton.game.GameMode;
import java.util.List;

/** 매칭 시작: 원하는 게임 모드 (복수 선택). 비었는지는 서비스에서 EMPTY_MODES로 검사 */
public record QueueRequest(List<GameMode> modes) {
}
