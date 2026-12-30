-- 로그인한 기기. 기기마다 언제 열었는지 보여 주고, 다른 기기에서 로그아웃시킬 때 쓴다 (domain.device).
-- device_key: 앱이 설치될 때 만든 임의의 값. 같은 사람이 같은 기기로 다시 로그인하면 같은 행을 쓴다.
-- session_no: 토큰에 함께 넣는 번호. 로그아웃하면 하나 올라가고, 그보다 작은 번호의 토큰은 더 받지 않는다.
-- auth_time: 이 기기가 쓴 소셜 로그인 시각. 앱은 저장해 둔 로그인으로 스스로 다시 들어오므로, 로그아웃한 뒤 같은 로그인을 다시 받지 않는 데 쓴다.
--            그래서 로그아웃한 기기의 행도 남긴다 (꺼져 있던 기기가 한참 뒤에 켜질 수 있다).
CREATE TABLE login_devices (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    device_key VARCHAR(64) NOT NULL COMMENT '앱이 만든 기기 값',
    name VARCHAR(40) NOT NULL COMMENT '기기 목록에 보일 이름',
    platform VARCHAR(20) NOT NULL COMMENT 'IPHONE, IPAD, ANDROID_PHONE, ANDROID_TABLET, WEB',
    app_version VARCHAR(20) NULL,
    session_no INT NOT NULL COMMENT '지금 받는 토큰의 번호',
    signed_in BIT(1) NOT NULL COMMENT '로그인해 있는지',
    auth_time BIGINT NOT NULL COMMENT '마지막으로 쓴 소셜 로그인 시각 (epoch 초)',
    opened_at DATETIME(6) NOT NULL COMMENT '마지막으로 앱을 연 시각',
    signed_out_at DATETIME(6) NULL COMMENT '마지막으로 로그아웃한 시각',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_login_devices_user_key UNIQUE (user_id, device_key),
    CONSTRAINT fk_login_devices_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_login_devices_signed_out_at (signed_out_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- 푸시 토큰이 어느 기기의 것인지. 기기를 로그아웃시키면 그 기기로 가던 푸시도 멈춘다.
-- NULL 은 기기 정보를 보내지 않는 앱이 등록한 토큰이라, 전환 중 이전 버전 서버의 insert 도 그대로 된다.
ALTER TABLE user_device_tokens
    ADD COLUMN login_device_id BIGINT NULL COMMENT '이 토큰을 등록한 기기 (login_devices.id)',
    ADD CONSTRAINT fk_user_device_tokens_login_device FOREIGN KEY (login_device_id) REFERENCES login_devices (id) ON DELETE SET NULL;
