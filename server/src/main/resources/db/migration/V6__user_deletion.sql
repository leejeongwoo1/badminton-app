-- 회원 탈퇴 = 익명화 (#39). 게임 기록은 함께 친 다른 사람의 기록이기도 해서 사용자 행은 남기고 개인 정보만 지운다.
-- 탈퇴하면 email·nickname·password_hash를 NULL로 → 같은 이메일·닉네임으로 다시 가입할 수 있다 (UNIQUE는 NULL끼리 겹쳐도 됨).
-- 남는 것: 성별·급수·MMR·가입 시각(이것만으로는 누구인지 알 수 없음), 게임·점수·체크인 기록.
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;

ALTER TABLE users
    ALTER COLUMN email DROP NOT NULL,
    ALTER COLUMN nickname DROP NOT NULL,
    ALTER COLUMN password_hash DROP NOT NULL;

-- 탈퇴 안 한 사용자는 개인 정보가 모두 있고, 탈퇴한 사용자는 하나도 없다
ALTER TABLE users ADD CONSTRAINT ck_users_deleted_anonymized CHECK (
    (deleted_at IS NULL AND email IS NOT NULL AND nickname IS NOT NULL AND password_hash IS NOT NULL)
    OR (deleted_at IS NOT NULL AND email IS NULL AND nickname IS NULL AND password_hash IS NULL)
);
