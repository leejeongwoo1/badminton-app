package io.github.leejeongwoo1.badminton.me.dto;

import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import java.time.Instant;
import java.util.List;

/**
 * GET /me/current: 앱 메인 화면을 그리는 데 필요한 것 전부. 해당 없는 항목은 null.
 * - checkIn: 체크인 중일 때
 * - queue: 매칭 대기 중(QUEUED)일 때
 * - game: 코트 대기(MATCHED)·게임 중(PLAYING)·결과 입력 중(AWAITING_RESULT)일 때 그 게임
 * - pendingResultGameId: 결과 입력 중(AWAITING_RESULT)일 때 점수를 내야 하는 게임
 */
public record MeCurrentResponse(CheckIn checkIn, Queue queue, GameSummary game, Long pendingResultGameId) {

    public static final MeCurrentResponse NONE = new MeCurrentResponse(null, null, null, null);

    public record CheckIn(Long checkInId, Long gymId, String gymName, CheckInStatus status, Instant checkedInAt) {
    }

    public record Queue(Long queueEntryId, List<GameMode> modes, Instant enqueuedAt) {
    }
}
