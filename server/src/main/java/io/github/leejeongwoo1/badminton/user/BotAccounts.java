package io.github.leejeongwoo1.badminton.user;

import java.util.Locale;

/**
 * 개발용 봇 계정 규칙. 봇은 이메일 도메인(@bot.local)으로만 구분한다 (스키마에 봇 표시 없음).
 * 봇을 만드는 기능은 local 프로필에만 있고({@code dev} 패키지), 회원가입은 이 도메인을 거부한다.
 */
public final class BotAccounts {

    public static final String EMAIL_DOMAIN = "@bot.local";

    /** SQL LIKE 패턴 */
    public static final String EMAIL_LIKE = "%" + EMAIL_DOMAIN;

    private BotAccounts() {
    }

    public static boolean isBotEmail(String email) {
        return email != null && email.toLowerCase(Locale.ROOT).endsWith(EMAIL_DOMAIN);
    }
}
