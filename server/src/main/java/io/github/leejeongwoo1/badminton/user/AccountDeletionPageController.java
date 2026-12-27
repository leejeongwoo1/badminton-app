package io.github.leejeongwoo1.badminton.user;

import io.github.leejeongwoo1.badminton.auth.AuthRateLimit;
import io.github.leejeongwoo1.badminton.global.error.BusinessException;
import io.github.leejeongwoo1.badminton.global.error.ErrorCode;
import io.github.leejeongwoo1.badminton.global.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 웹에서 계정 삭제 (Google Play 요건: 앱 밖에서도 삭제를 요청할 수 있는 주소). 토큰 없이 이메일+비밀번호로.
 * 스토어 등록정보의 "계정 삭제 URL" = https://badminton-match-api.fly.dev/account/delete
 * 화면에 사용자 입력을 다시 찍지 않는다 (HTML 주입 방지). 횟수 제한은 로그인과 같다.
 */
@Controller
@RequestMapping("/account/delete")
public class AccountDeletionPageController {

    private static final String FORM = """
            <form method="post" action="/account/delete">
              <label for="email">이메일</label>
              <input id="email" name="email" type="email" required autocomplete="username">
              <label for="password">비밀번호</label>
              <input id="password" name="password" type="password" required autocomplete="current-password">
              <label class="check"><input type="checkbox" name="confirm" value="yes" required>
                위 내용을 확인했고, 계정을 삭제합니다.</label>
              <button type="submit">계정 삭제</button>
            </form>""";

    private final String page;
    private final AccountDeletionService accountDeletionService;
    private final AuthRateLimit authRateLimit;
    private final ClientIpResolver clientIpResolver;

    public AccountDeletionPageController(AccountDeletionService accountDeletionService, AuthRateLimit authRateLimit,
                                         ClientIpResolver clientIpResolver) {
        this.accountDeletionService = accountDeletionService;
        this.authRateLimit = authRateLimit;
        this.clientIpResolver = clientIpResolver;
        try {
            this.page = new ClassPathResource("web/account-delete.html").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GetMapping
    public ResponseEntity<String> form() {
        return html(HttpStatus.OK, "", FORM);
    }

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> delete(@RequestParam(defaultValue = "") String email,
                                         @RequestParam(defaultValue = "") String password,
                                         @RequestParam(defaultValue = "") String confirm,
                                         HttpServletRequest request) {
        if (email.isBlank() || password.isBlank() || !"yes".equals(confirm)) {
            return error(HttpStatus.BAD_REQUEST, "이메일과 비밀번호를 입력하고 확인란에 체크해 주세요.");
        }
        try {
            authRateLimit.beforeLogin(clientIpResolver.resolve(request), email);
            try {
                accountDeletionService.deleteByEmail(email.trim(), password);
            } catch (BusinessException e) {
                if (e.getErrorCode() == ErrorCode.INVALID_CREDENTIALS) {
                    authRateLimit.loginFailed(email);
                }
                throw e;
            }
        } catch (BusinessException e) {
            return error(e.getErrorCode().getStatus(), e.getErrorCode().getMessage());
        }
        return html(HttpStatus.OK, "<div class=\"notice done\"><b>계정을 삭제했어요.</b> 그동안 이용해 주셔서 감사합니다.</div>", "");
    }

    private ResponseEntity<String> error(HttpStatusCode status, String message) {
        // message는 서버가 정한 문구(ErrorCode)뿐이라 이스케이프가 필요 없다
        return html(status, "<div class=\"notice error\">" + message + "</div>", FORM);
    }

    private ResponseEntity<String> html(HttpStatusCode status, String notice, String form) {
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .header("Content-Security-Policy",
                        "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(page.replace("{{notice}}", notice).replace("{{form}}", form));
    }
}
