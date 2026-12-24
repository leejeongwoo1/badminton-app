package io.github.leejeongwoo1.badminton.dev;

import io.github.leejeongwoo1.badminton.dev.dto.BotCreateRequest;
import io.github.leejeongwoo1.badminton.dev.dto.BotCreateResponse;
import io.github.leejeongwoo1.badminton.dev.dto.BotRemoveResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 개발용 봇 API. local 프로필에서만 등록된다 → 그 밖의 환경(운영 포함)에서는 경로 자체가 없어 404.
 * 로그인 토큰은 필요하다 (SecurityConfig 기본값).
 */
@Profile("local")
@RestController
@RequestMapping("/api/v1/dev/gyms/{gymId}/bots")
@RequiredArgsConstructor
public class BotController {

    private final BotService botService;

    /** POST : 봇 N명 체크인 + 매칭 대기 */
    @PostMapping
    public ResponseEntity<BotCreateResponse> create(@PathVariable Long gymId,
                                                    @Valid @RequestBody BotCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(botService.create(gymId, request));
    }

    /** DELETE : 그 체육관 봇 전부 체크아웃 */
    @DeleteMapping
    public BotRemoveResponse removeAll(@PathVariable Long gymId) {
        return botService.removeAll(gymId);
    }
}
