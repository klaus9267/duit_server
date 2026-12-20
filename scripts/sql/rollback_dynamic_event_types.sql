-- 서버를 행사 유형 테이블(V18~V20) 이전 이미지로 되돌릴 때 실행한다.
--
-- 이전 이미지는 행사·구독의 유형을 enum(기본 유형 11개)으로 읽는다. 관리자가 추가한 유형을 가리키는 행이 하나라도 있으면
-- 그 행이 든 행사 목록·상세·북마크·알림·구독 조회가 통째로 실패한다. 이 스크립트는
--   1) 지워진 기본 유형을 다시 넣고 (이전 이미지는 11개를 모두 쓰는데, 표에 없는 유형은 외래키가 막는다)
--   2) 새 유형의 행사를 옛 앱이 보던 유형(event_types.legacy_code)으로 바꾸고
--   3) 새 유형의 구독은 잠시 빼 둔다 (이전 이미지에는 그 유형이 없다)
-- 원래 값은 event_type_rollback_* 표에 남기고, 남긴 행만 바꾼다 (남기지 못한 행은 끝의 확인 쿼리에 남는다).
-- 표(event_types)·외래키·legacy_match 컬럼은 그대로 둔다:
-- 이전 이미지는 V18~V20 스키마에서도 동작한다. 새 이미지로 다시 올린 뒤 restore_dynamic_event_types.sql 로 되돌린다.
--
-- 여러 번 돌려도 된다. 배포 스크립트는 이전 이미지가 뜰 때까지(최대 3분) 새 이미지로 요청을 받으므로
-- 이전 이미지로 전환하기 전에 한 번, 전환한 직후에 한 번 더 돌린다 (그사이 새 유형으로 만든 행사·구독까지 옮긴다).
--
-- 운영 DB 에 쓰는 스크립트다. 실행 전 백업을 확인하고, 운영 책임자의 승인을 받아 실행한다.

-- 원래 값을 남길 표 (DDL 이라 각각 바로 커밋된다)
CREATE TABLE IF NOT EXISTS event_type_rollback_events
(
    id         BIGINT      NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS event_type_rollback_subscriptions LIKE subscriptions;

CREATE TABLE IF NOT EXISTS event_type_rollback_reinserted_types
(
    code VARCHAR(30) NOT NULL,
    PRIMARY KEY (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

START TRANSACTION;

-- 1) 지워진 기본 유형을 V18 의 값으로 다시 넣는다. 이름이 다른 유형과 겹치면 '_코드' 로 넣는다 (이전 이미지는 이름을 읽지 않는다)
INSERT INTO event_type_rollback_reinserted_types (code)
SELECT builtin.code
FROM (
      SELECT 'CONFERENCE' AS code
      UNION ALL SELECT 'SEMINAR'
      UNION ALL SELECT 'WEBINAR'
      UNION ALL SELECT 'WORKSHOP'
      UNION ALL SELECT 'CONTEST'
      UNION ALL SELECT 'CONTINUING_EDUCATION'
      UNION ALL SELECT 'EDUCATION'
      UNION ALL SELECT 'VOLUNTEER'
      UNION ALL SELECT 'TRAINING'
      UNION ALL SELECT 'SUPPORTERS'
      UNION ALL SELECT 'ETC'
     ) AS builtin
WHERE NOT EXISTS (SELECT 1 FROM event_types t WHERE t.code = builtin.code COLLATE utf8mb4_0900_ai_ci)
  AND NOT EXISTS (SELECT 1 FROM event_type_rollback_reinserted_types r WHERE r.code = builtin.code COLLATE utf8mb4_0900_ai_ci);

INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at)
SELECT seed.code,
       IF(EXISTS (SELECT 1 FROM event_types n WHERE n.name = seed.name COLLATE utf8mb4_0900_ai_ci), CONCAT('_', seed.code), seed.name),
       seed.description,
       seed.display_order,
       seed.code,
       NOW(6),
       NOW(6)
FROM (
      SELECT 'CONFERENCE' AS code, '컨퍼런스/학술대회' AS name,
             '학회·협회·대학이 여는 학술대회, 심포지엄, 컨퍼런스, 포럼. 여러 연자의 발표와 학술 교류가 중심이다. 학술대회의 초록·포스터 접수와 우수 발표 시상도 이 유형이다.' AS description,
             10 AS display_order
      UNION ALL
      SELECT 'SEMINAR', '세미나',
             '한 주제를 정해 연자의 강연을 듣고 질의응답하는 짧은 대면 행사. 세미나, 집담회, 특강, 설명회 등이다.',
             20
      UNION ALL
      SELECT 'WEBINAR', '웨비나',
             '온라인으로만 진행하는 실시간 강연·세미나. 대면과 온라인을 함께 하는 행사는 대면 행사의 유형을 따른다.',
             30
      UNION ALL
      SELECT 'WORKSHOP', '워크숍',
             '참가자가 직접 실습하거나 토의하며 함께 결과물을 만드는 소규모 참여형 행사.',
             40
      UNION ALL
      SELECT 'CONTEST', '공모전',
             '작품·논문·아이디어·사례를 공모해 심사하고 시상하는 대회. 학술대회의 초록 접수나 추첨으로 상품을 주는 퀴즈·댓글 이벤트는 공모전이 아니다.',
             50
      UNION ALL
      SELECT 'CONTINUING_EDUCATION', '보수교육',
             '간호사 면허 신고에 필요한 보수교육 시간(평점)을 인정하는 교육. 공지에 간호사 보수교육 인정이 적혀 있어야 한다. 의사 연수평점처럼 다른 직종의 평점만 주는 교육은 교육 유형이다.',
             60
      UNION ALL
      SELECT 'EDUCATION', '교육',
             '강의나 실습으로 지식과 술기를 배우는 교육과정·강좌. 주사·술기 교육, 자격 취득 과정, 전문교육과정, 연수강좌처럼 간호사 보수교육 인정이 없는 교육이다.',
             70
      UNION ALL
      SELECT 'VOLUNTEER', '봉사',
             '의료봉사, 건강 캠페인·행사 지원처럼 자원봉사자를 모집하는 활동.',
             80
      UNION ALL
      SELECT 'TRAINING', '연수',
             '기관을 방문하거나 머물며 일정 기간 배우는 연수 프로그램. 해외 연수, 기관 방문·교류 프로그램 등이다. 하루이틀 듣는 술기 교육은 교육 유형이다.',
             90
      UNION ALL
      SELECT 'SUPPORTERS', '서포터즈',
             '기관·기업의 서포터즈, 기자단, 홍보대사 같은 대외활동 참가자 모집.',
             100
      UNION ALL
      SELECT 'ETC', '기타',
             '다른 유형에 맞지 않는 행사. 퀴즈·댓글 이벤트, 챌린지, 장학생 모집 등이다.',
             110
     ) AS seed
WHERE NOT EXISTS (SELECT 1 FROM event_types t WHERE t.code = seed.code COLLATE utf8mb4_0900_ai_ci);

-- 2) 새 유형의 행사: 원래 유형을 남기고 대체 유형으로 바꾼다
INSERT INTO event_type_rollback_events (id, event_type)
SELECT moved.id, moved.event_type
FROM (SELECT id, event_type
      FROM events
      WHERE event_type NOT IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST', 'CONTINUING_EDUCATION',
                               'EDUCATION', 'VOLUNTEER', 'TRAINING', 'SUPPORTERS', 'ETC')) AS moved
ON DUPLICATE KEY UPDATE event_type = moved.event_type;

UPDATE events e
    JOIN event_type_rollback_events b ON b.id = e.id AND b.event_type = e.event_type
    JOIN event_types t ON t.code = e.event_type
SET e.event_type = t.legacy_code
WHERE e.event_type NOT IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST', 'CONTINUING_EDUCATION',
                           'EDUCATION', 'VOLUNTEER', 'TRAINING', 'SUPPORTERS', 'ETC');

-- 3) 새 유형의 구독: 남기고 뺀다
INSERT INTO event_type_rollback_subscriptions (id, user_id, type, keyword, host_id, event_type, company_id, created_at,
                                               volunteer_organization_id, region, sigungu, eligibility, legacy_match)
SELECT s.id, s.user_id, s.type, s.keyword, s.host_id, s.event_type, s.company_id, s.created_at,
       s.volunteer_organization_id, s.region, s.sigungu, s.eligibility, s.legacy_match
FROM subscriptions s
WHERE s.event_type NOT IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST', 'CONTINUING_EDUCATION',
                           'EDUCATION', 'VOLUNTEER', 'TRAINING', 'SUPPORTERS', 'ETC')
  AND NOT EXISTS (SELECT 1 FROM event_type_rollback_subscriptions b WHERE b.id = s.id);

DELETE s
FROM subscriptions s
    JOIN event_type_rollback_subscriptions b ON b.id = s.id AND b.event_type = s.event_type
WHERE s.event_type NOT IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST', 'CONTINUING_EDUCATION',
                           'EDUCATION', 'VOLUNTEER', 'TRAINING', 'SUPPORTERS', 'ETC');

COMMIT;

-- 4) 확인: 두 값 모두 0 이어야 이전 이미지로 전환한다. 0 이 아니면 원인(남기지 못한 행)을 고치고 다시 돌린다
SELECT COUNT(*) AS events_with_added_types
FROM events
WHERE event_type NOT IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST', 'CONTINUING_EDUCATION',
                         'EDUCATION', 'VOLUNTEER', 'TRAINING', 'SUPPORTERS', 'ETC');
SELECT COUNT(*) AS subscriptions_with_added_types
FROM subscriptions
WHERE event_type NOT IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST', 'CONTINUING_EDUCATION',
                         'EDUCATION', 'VOLUNTEER', 'TRAINING', 'SUPPORTERS', 'ETC');
