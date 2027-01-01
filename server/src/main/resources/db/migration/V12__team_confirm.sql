-- 팀 확인 단계 (docs/매칭 시스템.md "팀 확인과 해산 규칙", 2027-01-01)
-- 매칭되면 게임은 CONFIRMING(팀 확인 중)으로 만들어지고, 4명이 모두 3분 안에 "확인했어요"를 눌러야
-- WAITING_COURT(코트 대기 줄)에 들어간다. 코트 대기 줄 순서 = 4명 확인이 끝난 시각(team_confirmed_at).

-- 1) 확인 시각: 게임(4명 모두 확인한 시각 = 코트 대기 줄에 선 시각)과 참가자별
ALTER TABLE games ADD COLUMN team_confirmed_at TIMESTAMPTZ;
ALTER TABLE game_players ADD COLUMN team_confirmed_at TIMESTAMPTZ;

-- 2) 팀을 해산시킨 사람과 이유 (빠지기·확인 시간 초과 기록, 나중에 제재를 정할 때 쓴다)
--    DECLINED = 확인 전 "이번엔 빠질게요", LEFT = 확인 후 "팀에서 빠지기",
--    TIMEOUT = 3분 안에 확인 안 함, CHECKED_OUT = 코트 대기 중 체크아웃(자동 체크아웃 포함)
ALTER TABLE game_players ADD COLUMN left_reason VARCHAR(12)
    CHECK (left_reason IN ('DECLINED', 'LEFT', 'TIMEOUT', 'CHECKED_OUT'));

-- 3) 이미 코트를 기다리거나 시작한 게임은 예전 규칙대로 들어간 것이므로 확인을 마친 것으로 본다
UPDATE games SET team_confirmed_at = matched_at WHERE status <> 'CANCELLED';
UPDATE game_players p SET team_confirmed_at = g.matched_at
  FROM games g WHERE g.id = p.game_id AND g.status <> 'CANCELLED';

-- 4) 상태 값에 CONFIRMING 추가
ALTER TABLE games DROP CONSTRAINT games_status_check;
ALTER TABLE games ADD CONSTRAINT games_status_check CHECK (status IN (
    'CONFIRMING', 'WAITING_COURT', 'IN_PROGRESS', 'ENDED', 'CONFIRMED', 'VOIDED', 'CANCELLED'));
