-- 관리자 로그인 2단계 인증 (AdminAuthService)
--
-- admin_login_challenges: 비밀번호는 맞았지만 신뢰 기기가 아니라 Discord 로 보낸 6자리 코드 확인을 기다리는 로그인.
--   token_hash: 로그인 응답으로 준 확인 토큰의 SHA-256 (hex). 확인 요청은 이 값으로 찾는다.
--   code_hash: 인증 코드를 확인 토큰을 키로 HMAC-SHA256 한 값. 코드 원문은 두지 않는다.
--   failed_attempts 가 5 가 되거나 expires_at 이 지나거나 verified_at 이 채워지면 더는 쓸 수 없다.
--   관리자마다 최근 10분 안에 만든 행 수로 코드 요청을 제한한다 (idx_admin_login_challenges_admin_created).
--
-- admin_trusted_devices: 인증 코드를 확인한 브라우저. 기기 토큰의 SHA-256 만 두고, expires_at 까지 인증 코드 없이 로그인한다.
--
-- 관리자를 해제(admins 행 삭제)하면 두 테이블의 행도 함께 지운다.
-- 이전 버전 서버는 두 테이블을 쓰지 않으므로 blue-green 전환 중에도 그대로 동작한다.
CREATE TABLE admin_login_challenges (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    admin_id        BIGINT       NOT NULL,
    token_hash      VARCHAR(64)  NOT NULL,
    code_hash       VARCHAR(64)  NOT NULL,
    ip_address      VARCHAR(45)  NOT NULL,
    user_agent      VARCHAR(500) NULL,
    expires_at      DATETIME(6)  NOT NULL,
    failed_attempts INT          NOT NULL,
    verified_at     DATETIME(6)  NULL,
    created_at      DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_admin_login_challenges_token_hash UNIQUE (token_hash),
    INDEX idx_admin_login_challenges_admin_created (admin_id, created_at),
    CONSTRAINT fk_admin_login_challenges_admin FOREIGN KEY (admin_id) REFERENCES admins (id) ON DELETE CASCADE
);

CREATE TABLE admin_trusted_devices (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    admin_id    BIGINT       NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL,
    ip_address  VARCHAR(45)  NOT NULL,
    user_agent  VARCHAR(500) NULL,
    expires_at  DATETIME(6)  NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_admin_trusted_devices_token_hash UNIQUE (token_hash),
    INDEX idx_admin_trusted_devices_admin (admin_id),
    CONSTRAINT fk_admin_trusted_devices_admin FOREIGN KEY (admin_id) REFERENCES admins (id) ON DELETE CASCADE
);
