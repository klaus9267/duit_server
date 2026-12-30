-- 공고 글에서 읽어 낸 기관 종류·받는 경력·근무. 목록과 개수를 SQL 로 거르는 데 쓴다 (domain.job.reading).
-- career_bits: 받는 경력 구간의 비트 합 (JobCareer). shift_bits: 고른 근무로 일할 자리가 있는지를 고르는 경우마다 비트 하나로 (JobShiftTime).
-- 값은 동기화할 때 서버가 채운다. NULL 은 아직 읽지 않은 공고라 전환 중 이전 버전 서버의 insert 도 그대로 되고, 다음 동기화 때 채워진다.
ALTER TABLE job_postings
    ADD COLUMN facility_type VARCHAR(20) NULL COMMENT '기관 종류 (HOSPITAL, CARE_HOSPITAL, CARE_FACILITY, OTHER)',
    ADD COLUMN career_bits INT NULL COMMENT '받는 경력 구간 (JobCareer 비트 합)',
    ADD COLUMN shift_bits INT NULL COMMENT '일할 수 있는 근무 (JobShiftTime 비트 합, 알 수 없으면 0)';
