-- 체육관 대표번호를 항상 하이픈이 들어간 모양으로 맞춘다 (PhoneNumber.normalize와 같은 규칙)
-- 02-123-4567, 02-1234-5678, 031-123-4567, 010-1234-5678, 1588-1234. 규칙에 안 맞는 값은 그대로 둔다
UPDATE gyms g
SET phone = CASE
        WHEN n.d ~ '^1\d{7}$'      THEN substr(n.d, 1, 4) || '-' || substr(n.d, 5)
        WHEN n.d ~ '^02\d{7,8}$'   THEN substr(n.d, 1, 2) || '-' || substr(n.d, 3, length(n.d) - 6) || '-' || right(n.d, 4)
        WHEN n.d ~ '^0[13-9]\d{8,9}$' THEN substr(n.d, 1, 3) || '-' || substr(n.d, 4, length(n.d) - 7) || '-' || right(n.d, 4)
        ELSE g.phone
    END
FROM (SELECT id, regexp_replace(phone, '\D', '', 'g') AS d FROM gyms WHERE phone IS NOT NULL) n
WHERE g.id = n.id;
