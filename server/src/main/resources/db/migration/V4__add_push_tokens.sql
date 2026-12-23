-- 푸시(FCM) 토큰: 한 계정 = 한 기기라 사용자당 1개.
-- 같은 폰으로 다른 계정이 로그인하면 토큰이 그 계정으로 옮겨가야 하므로 token도 UNIQUE.
CREATE TABLE push_tokens (
    user_id     BIGINT       PRIMARY KEY REFERENCES users (id),
    token       VARCHAR(512) NOT NULL UNIQUE,
    updated_at  TIMESTAMPTZ  NOT NULL
);
