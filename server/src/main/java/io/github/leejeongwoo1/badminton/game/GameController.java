package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.game.dto.TeamConfirmResponse;
import io.github.leejeongwoo1.badminton.matching.TeamService;

import io.github.leejeongwoo1.badminton.game.dto.GameDetailResponse;
import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ResultRequest;
import io.github.leejeongwoo1.badminton.game.dto.ResultResponse;
import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/games/{gameId}")
@RequiredArgsConstructor
public class GameController {

    private final GameResultService gameResultService;
    private final GameQueryService gameQueryService;
    private final TeamService teamService;

    /** GET /api/v1/games/{gameId} : 게임 상세 (참가자만) */
    @GetMapping
    public ResponseEntity<GameDetailResponse> getDetail(@CurrentUserId Long userId, @PathVariable Long gameId) {
        return ResponseEntity.ok(gameQueryService.getDetail(userId, gameId));
    }

    /** POST /api/v1/games/{gameId}/confirm : 팀 확인 ("확인했어요") */
    @PostMapping("/confirm")
    public ResponseEntity<TeamConfirmResponse> confirm(@CurrentUserId Long userId, @PathVariable Long gameId) {
        return ResponseEntity.ok(teamService.confirm(userId, gameId));
    }

    /** POST /api/v1/games/{gameId}/leave : 팀에서 빠지기 (확인 전·코트 대기 중) → 팀 해산 */
    @PostMapping("/leave")
    public ResponseEntity<Void> leave(@CurrentUserId Long userId, @PathVariable Long gameId) {
        teamService.leave(userId, gameId);
        return ResponseEntity.noContent().build();
    }

    /** POST /api/v1/games/{gameId}/no-shows : 불참 신고 */
    @PostMapping("/no-shows")
    public ResponseEntity<Void> reportNoShow(@CurrentUserId Long userId, @PathVariable Long gameId,
                                             @RequestBody NoShowRequest request) {
        gameResultService.reportNoShow(userId, gameId, request);
        return ResponseEntity.noContent().build();
    }

    /** POST /api/v1/games/{gameId}/result : 승패 고르기 (게임의 첫 제출 = 게임 종료) */
    @PostMapping("/result")
    public ResponseEntity<ResultResponse> report(@CurrentUserId Long userId, @PathVariable Long gameId,
                                                 @Valid @RequestBody ResultRequest request) {
        return ResponseEntity.ok(gameResultService.report(userId, gameId, request));
    }
}
