-- 병원 채용 페이지 공고(source_type 'HOSPITAL')를 세 번째 출처로 받는다. source_type 은 VARCHAR(30) 이라 컬럼은 그대로 둔다.
-- duplicate_hint_ids: 수집 출처(듀잇 서퍼)가 같은 공고라고 판정한 고용24·잡알리오 공고 ID 목록(쉼표 구분).
--   중복 판정이 기간을 확인한 뒤 duplicate_of_id 로 옮긴다. NULL 허용이라 전환 중 이전 버전 서버의 insert 도 그대로 된다.
ALTER TABLE job_postings
    ADD COLUMN duplicate_hint_ids VARCHAR(500) NULL COMMENT '수집 출처가 같은 공고라고 알려 준 우선 출처 공고 ID (쉼표 구분)';
