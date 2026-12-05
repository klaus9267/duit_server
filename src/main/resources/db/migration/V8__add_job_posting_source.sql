-- 채용공고 출처(고용24, 잡알리오) 구분과 출처 간 중복 공고 표시
--
-- 1) job_sync_states.source_type
--    Flyway 도입 전 ddl-auto 시절 Hibernate 가 만든 테이블이라 MySQL 네이티브 ENUM('WORK24') 일 수 있다.
--    그대로 두면 'ALIO' insert 가 1265 (Data truncated) 로 실패한다 (V3 alarms.type 과 같은 문제). VARCHAR 로 통일한다.
ALTER TABLE job_sync_states MODIFY COLUMN source_type VARCHAR(30) NOT NULL;

-- 2) job_postings.source_type, duplicate_of_id
--    기존 공고는 모두 고용24 공고다. DEFAULT 는 blue-green 전환 중 이전 버전 서버가 source_type 없이 insert 해도 고용24로 남게 한다.
--    duplicate_of_id 는 잡알리오 공고가 같은 고용24 공고와 겹칠 때 그 고용24 공고 ID 를 담는다. 값이 있으면 목록에 노출하지 않는다.
--    공고는 삭제하지 않고 비활성화만 하므로 FK 는 두지 않는다 (컬럼 추가만으로 끝나 테이블 재작성이 없다).
ALTER TABLE job_postings
    ADD COLUMN source_type VARCHAR(30) NOT NULL DEFAULT 'WORK24' COMMENT '수집 출처',
    ADD COLUMN duplicate_of_id BIGINT NULL COMMENT '같은 공고로 판정된 고용24 공고 ID (목록 미노출)';
