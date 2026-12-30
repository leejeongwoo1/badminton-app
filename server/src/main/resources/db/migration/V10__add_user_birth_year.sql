-- 출생연도 (첫 화면 체육관 카드의 '주 연령대'용). 생년월일 전체는 받지 않는다.
-- 기존 회원은 값이 없어서 NULL 허용 (신규 가입은 서버에서 필수로 검사). 탈퇴하면 NULL로 지운다.
ALTER TABLE users ADD COLUMN birth_year INTEGER;

ALTER TABLE users ADD CONSTRAINT ck_users_birth_year
    CHECK (birth_year IS NULL OR birth_year BETWEEN 1900 AND 2100);
