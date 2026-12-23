package io.github.leejeongwoo1.badminton.game;

import io.github.leejeongwoo1.badminton.game.dto.NoShowRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreRequest;
import io.github.leejeongwoo1.badminton.game.dto.ScoreResponse;
import io.github.leejeongwoo1.badminton.global.security.CurrentUserId;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/games/{gameId}")
@RequiredArgsConstructor
public class GameController {

    private final GameResultService gameResultService;

    /** POST /api/v1/games/{gameId}/no-shows : 불참 신고 */
    @PostMapping("/no-shows")
    public ResponseEntity<Void> reportNoShow(@CurrentUserId Long userId, @PathVariable Long gameId,
                                             @RequestBody NoShowRequest request) {
        gameResultService.reportNoShow(userId, gameId, request);
        return ResponseEntity.noContent().build();
    }

    /** POST /api/v1/games/{gameId}/scores : 점수 제출 (첫 제출 = 게임 종료) */
    @PostMapping("/scores")
    public ResponseEntity<ScoreResponse> submit(@CurrentUserId Long userId, @PathVariable Long gameId,
                                                @Valid @RequestBody ScoreRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gameResultService.submit(userId, gameId, request));
    }

    /** PUT /api/v1/games/{gameId}/scores/me : 내 점수 수정 */
    @PutMapping("/scores/me")
    public ResponseEntity<ScoreResponse> updateMine(@CurrentUserId Long userId, @PathVariable Long gameId,
                                                    @Valid @RequestBody ScoreRequest request) {
        return ResponseEntity.ok(gameResultService.updateMine(userId, gameId, request));
    }
}
