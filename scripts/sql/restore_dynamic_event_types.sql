-- rollback_dynamic_event_types.sql 로 옮긴 행사 유형·구독을 되돌린다. 새 이미지(V18 이후)를 다시 올린 뒤에 실행한다.
--
-- - 행사: 되돌린 사이에 유형이 바뀌지 않은 행사(지금 유형이 그때 바꾼 대체 유형 그대로)만 원래 유형으로 돌린다.
--   그사이 관리자가 고친 유형은 지킨다
-- - 구독: 빼 둔 구독을 다시 넣는다. 그사이 탈퇴한 사용자의 구독, 지워진 유형의 구독, 같은 구독이 다시 생긴 것은 넣지 않는다
-- - 되돌릴 때 다시 넣은 기본 유형은 그동안 행사·구독이 생기지 않았고 다른 유형의 대체 유형도 아니면 다시 지운다
-- 행사 응답 캐시는 TTL(3~5분) 안에 원래 유형으로 바뀐다.
-- 끝의 확인 쿼리로 되돌리지 못한 행을 본 뒤, cleanup_dynamic_event_types_rollback.sql 로 남긴 표를 따로 지운다.
--
-- 운영 DB 에 쓰는 스크립트다. 실행 전 백업을 확인하고, 운영 책임자의 승인을 받아 실행한다.
START TRANSACTION;

UPDATE events e
    JOIN event_type_rollback_events b ON b.id = e.id
    JOIN event_types t ON t.code = b.event_type
SET e.event_type = b.event_type
WHERE e.event_type = t.legacy_code;

INSERT INTO subscriptions (id, user_id, type, keyword, host_id, event_type, company_id, created_at,
                           volunteer_organization_id, region, sigungu, eligibility, legacy_match)
SELECT b.id, b.user_id, b.type, b.keyword, b.host_id, b.event_type, b.company_id, b.created_at,
       b.volunteer_organization_id, b.region, b.sigungu, b.eligibility, b.legacy_match
FROM event_type_rollback_subscriptions b
WHERE EXISTS (SELECT 1 FROM users u WHERE u.id = b.user_id)
  AND EXISTS (SELECT 1 FROM event_types t WHERE t.code = b.event_type)
  AND NOT EXISTS (SELECT 1 FROM subscriptions s WHERE s.id = b.id)
  AND NOT EXISTS (SELECT 1
                  FROM subscriptions s
                  WHERE s.user_id = b.user_id
                    AND s.type = b.type
                    AND s.event_type = b.event_type);

-- 대체 유형으로 쓰는 유형(o)은 같은 표라 서브쿼리 대신 조인으로 본다 (MySQL 1093)
DELETE t
FROM event_types t
    JOIN event_type_rollback_reinserted_types r ON r.code = t.code
    LEFT JOIN event_types o ON o.legacy_code = t.code AND o.code <> t.code
WHERE o.code IS NULL
  AND NOT EXISTS (SELECT 1 FROM events e WHERE e.event_type = t.code)
  AND NOT EXISTS (SELECT 1 FROM subscriptions s WHERE s.event_type = t.code);

COMMIT;

-- 확인 1: 원래 유형으로 돌리지 않은 행사 (그사이 관리자가 유형을 바꿨거나 지운 행사)
SELECT b.id AS event_id, b.event_type AS type_before_rollback, e.event_type AS type_now
FROM event_type_rollback_events b
    LEFT JOIN events e ON e.id = b.id
WHERE e.id IS NULL
   OR e.event_type <> b.event_type;

-- 확인 2: 다시 넣지 않은 구독 (탈퇴한 사용자, 지워진 유형, 같은 구독이 다시 생긴 경우)
SELECT b.id AS subscription_id, b.user_id, b.event_type
FROM event_type_rollback_subscriptions b
WHERE NOT EXISTS (SELECT 1 FROM subscriptions s WHERE s.id = b.id);

-- 확인 3: 되돌리는 동안 쓰였거나 다른 유형의 대체 유형이라 남긴 기본 유형. 이름이 '_코드' 면 관리자 화면에서 고친다
SELECT t.code, t.name
FROM event_types t
    JOIN event_type_rollback_reinserted_types r ON r.code = t.code;
