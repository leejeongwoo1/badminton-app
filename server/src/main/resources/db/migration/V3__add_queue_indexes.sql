-- 체크인 1개당 "대기 중(WAITING)" 대기열 항목은 1개만 (조건부 UPDATE의 마지막 안전장치)
CREATE UNIQUE INDEX uq_queue_entries_waiting_check_in ON queue_entries (check_in_id) WHERE status = 'WAITING';
-- 게임 해체·코트 배정 때 게임의 참가자 항목 찾기
CREATE INDEX ix_queue_entries_game ON queue_entries (game_id);
