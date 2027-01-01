package io.github.leejeongwoo1.badminton.me.dto;

import io.github.leejeongwoo1.badminton.checkin.CheckInStatus;
import io.github.leejeongwoo1.badminton.game.GameMode;
import io.github.leejeongwoo1.badminton.game.GameStatus;
import io.github.leejeongwoo1.badminton.game.dto.GameSummary;
import java.time.Instant;
import java.util.List;

/**
 * GET /me/current: 앱 메인 화면을 그리는 데 필요한 것 전부. 해당 없는 항목은 null.
 * - checkIn: 체크인 중일 때
 * - queue: 매칭 대기 중(QUEUED)일 때
 * - game: 매칭됨(MATCHED: 팀 확인 중·코트 대기)·게임 중(PLAYING)일 때 그 게임 (확인 전에는 다른 3명 숨김)
 * - pendingResultGameId: 승패를 모으는 중(ENDED)인데 내가 아직 안 고른 게임 (앱이 결과 팝업을 띄움)
 * - lastGame: 이번 체크인에서 끝난(승패 모으는 중·확정·무효) 마지막 게임. 결과(MMR) 확인용
 */
public record MeCurrentResponse(CheckIn checkIn, Queue queue, GameSummary game, Long pendingResultGameId,
                                LastGame lastGame) {

    public static final MeCurrentResponse NONE = new MeCurrentResponse(null, null, null, null, null);

    public record CheckIn(Long checkInId, Long gymId, String gymName, CheckInStatus status, Instant checkedInAt) {
    }

    public record Queue(Long queueEntryId, List<GameMode> modes, Instant enqueuedAt) {
    }

    /** 자세한 내용(승패·MMR)은 GET /games/{gameId} */
    public record LastGame(Long gameId, GameStatus status) {
    }
}
