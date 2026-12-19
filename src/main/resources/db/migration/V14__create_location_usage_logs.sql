-- 위치정보 이용사실 확인자료 (위치정보법 제16조 제2항)
--
-- 로그인한 사용자가 기기 위치로 채용공고를 검색하면 누가(user_id)·언제(used_at)·무엇에(purpose) 썼는지 남긴다.
-- 위치 값은 남기지 않는다. 6개월이 지나면 매일 지우고(LocationUsageRetentionScheduler), 회원 탈퇴 시 함께 지운다.
CREATE TABLE location_usage_logs (
    id       BIGINT      NOT NULL AUTO_INCREMENT,
    user_id  BIGINT      NOT NULL,
    purpose  VARCHAR(30) NOT NULL,
    used_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_location_usage_logs_user_used_at (user_id, used_at),
    INDEX idx_location_usage_logs_used_at (used_at),
    CONSTRAINT fk_location_usage_logs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
