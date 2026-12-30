-- 지원 일정 (domain.jobapplication). 회원이 지원하려는 공고마다 한 행. 기기끼리 맞춘다 (revision ~ deleted 의 뜻은 V27, V34).
--
-- *_manual 이 참이면 본인이 정한 날짜라(비운 것도) 공고가 바뀌어도 그대로 둔다. 거짓이면 공고에서 읽은 날짜를 따라간다.
-- posting_* 은 공고에 적혀 있던 날짜다. 지금 공고와 견주어 바뀐 것만 알리려고 서버만 쓴다.
-- job_posting_id 에는 외래키를 두지 않는다. 공고를 내려도 회원의 기록은 남는다.
-- 붙었는지 떨어졌는지와 수험번호를 담는 칸은 만들지 않는다.
CREATE TABLE job_applications (
    user_id BIGINT NOT NULL,
    job_posting_id BIGINT NOT NULL,
    applied_on DATE NULL COMMENT '지원한 날. NULL 은 준비 중',
    document_result_on DATE NULL COMMENT '서류 발표일',
    document_result_manual BIT(1) NOT NULL,
    interview_on DATE NULL COMMENT '면접일. 며칠에 걸치면 첫날',
    interview_until DATE NULL COMMENT '면접이 며칠에 걸치면 마지막 날',
    interview_manual BIT(1) NOT NULL,
    final_result_on DATE NULL COMMENT '최종 발표일',
    final_result_manual BIT(1) NOT NULL,
    alarm BIT(1) NOT NULL COMMENT '발표날 아침과 면접 전날 저녁, 날짜가 바뀌었을 때 알린다',
    posting_document_result_on DATE NULL,
    posting_interview_on DATE NULL,
    posting_interview_until DATE NULL,
    posting_final_result_on DATE NULL,
    revision BIGINT NOT NULL,
    changed_revision BIGINT NOT NULL,
    changed_at BIGINT NOT NULL,
    changed_by BIGINT NULL,
    deleted BIT(1) NOT NULL,
    PRIMARY KEY (user_id, job_posting_id),
    INDEX idx_job_applications_user_revision (user_id, revision),
    INDEX idx_job_applications_job_posting (job_posting_id),
    CONSTRAINT fk_job_applications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
