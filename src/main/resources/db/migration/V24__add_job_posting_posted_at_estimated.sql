-- 등록일을 몰라 처음 본 날로 대신한 공고. 앱이 "지금 뽑는 곳" 처럼 새 공고를 모아 보일 때 뺀다.
-- 값은 병원 채용 페이지 공고를 동기화할 때 채운다. 기본값이 있어 전환 중 이전 버전 서버의 insert 도 그대로 된다.
ALTER TABLE job_postings
    ADD COLUMN posted_at_estimated BIT(1) NOT NULL DEFAULT b'0' COMMENT '등록일을 몰라 처음 본 날로 대신했는지';
