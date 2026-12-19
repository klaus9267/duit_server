-- 관리자 비밀번호 실패 기록 (AdminAuthService)
--
-- 접속 주소별 실패 횟수(banned_ips)와 별개로 관리자 계정마다 실패를 센다.
-- 최근 1시간 실패가 10번이면 신뢰 기기 토큰 없이 오는 로그인은 비밀번호를 확인하지 않고 거절한다 (idx_admin_login_failures_admin_created).
-- 존재하지 않는 관리자 ID 로 온 실패는 남기지 않는다.
--
-- 관리자를 해제(admins 행 삭제)하면 이 테이블의 행도 함께 지운다.
-- 이전 버전 서버는 이 테이블을 쓰지 않으므로 blue-green 전환 중에도 그대로 동작한다.
CREATE TABLE admin_login_failures (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    admin_id    BIGINT      NOT NULL,
    ip_address  VARCHAR(45) NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_admin_login_failures_admin_created (admin_id, created_at),
    CONSTRAINT fk_admin_login_failures_admin FOREIGN KEY (admin_id) REFERENCES admins (id) ON DELETE CASCADE
);
