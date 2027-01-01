-- 점수 → 승패 (docs/매칭 시스템.md "승패 집계", 2027-01-01)
-- 점수는 받지도 저장하지도 않는다. 참가자마다 이겼어요/졌어요를 1번 고르고,
-- 제출한 결과를 팀 기준으로 바꿔 모두 같을 때만 MMR에 반영한다(다르거나 0건이면 VOIDED).

-- 1) 참가자가 고른 결과
ALTER TABLE game_players
    ADD COLUMN reported_result VARCHAR(4) CHECK (reported_result IN ('WIN', 'LOSS')),
    ADD COLUMN reported_at     TIMESTAMPTZ;

-- 2) 확정된 게임의 이긴 팀
ALTER TABLE games ADD COLUMN winner_team VARCHAR(1) CHECK (winner_team IN ('A', 'B'));

UPDATE games
   SET winner_team = CASE WHEN team_a_score > team_b_score THEN 'A' ELSE 'B' END
 WHERE status = 'CONFIRMED' AND team_a_score IS NOT NULL AND team_b_score IS NOT NULL;

-- 3) 결과를 모으던 게임(점수 입력 대기·불일치)은 MMR 반영 없이 무효, 점수 입력 중이던 사람은 휴식
UPDATE games SET status = 'VOIDED' WHERE status IN ('COLLECTING_SCORES', 'DISPUTED');
UPDATE check_ins SET status = 'RESTING' WHERE status = 'AWAITING_RESULT';

-- 4) 점수 저장 제거
DROP TABLE score_submissions;
ALTER TABLE games DROP COLUMN team_a_score, DROP COLUMN team_b_score;

-- 5) 상태 값: 게임 COLLECTING_SCORES·DISPUTED → ENDED(게임 끝, 승패 모으는 중), 사용자 AWAITING_RESULT 제거
ALTER TABLE games DROP CONSTRAINT games_status_check;
ALTER TABLE games ADD CONSTRAINT games_status_check CHECK (status IN (
    'WAITING_COURT', 'IN_PROGRESS', 'ENDED', 'CONFIRMED', 'VOIDED', 'CANCELLED'));

ALTER TABLE check_ins DROP CONSTRAINT check_ins_status_check;
ALTER TABLE check_ins ADD CONSTRAINT check_ins_status_check CHECK (status IN (
    'RESTING', 'QUEUED', 'MATCHED', 'PLAYING', 'CHECKED_OUT'));
