-- 알람을 폰 밖에서도 챙기기 (domain.wake, rules/wake.md)
--
-- wake_phones: 알람을 울리는 폰. 한 사람에 하나이고, 마지막으로 알람을 맡긴 폰이다.
--   맡긴 뒤로 그 폰이 로그아웃했으면(login_devices.session_no 가 달라졌으면) 없는 것으로 본다.
--   confirmed_revision 번(sync_states.revision)까지 받은 근무와 설정으로 알람을 맞췄다는 뜻이다. 그 뒤에 바뀐 것이 있으면 폰의 알람은 아직 예전 것이다.
-- wake_alarms: 폰이 맡긴 알람. 울리고 10분 동안 일어났다는 답이 없으면 깨워 주기로 한 사람에게 알리고 태블릿을 울린다. 울린 다음 날 지운다.
-- wake_helpers: 깨워 달라고 부탁한 것. 상대가 받아 준 뒤에만(accepted_at) 알린다. 거절한 것은 부탁한 사람에게 알리지 않는다.
--   한 사람이 같은 사람에게 한 부탁은 한 행이고, 지금 부탁해 둔 것(released_at 이 비어 있는 것)은 한 사람에 하나다.
--   깨워 주기로 한 사람이 탈퇴하면 helper_id 만 비운다. 그 사람이 깨워 줄 줄 알고 자지 않게, 저녁에 알린 뒤에 지운다.
CREATE TABLE wake_phones (
    user_id BIGINT NOT NULL,
    login_device_id BIGINT NOT NULL COMMENT '알람을 울리는 폰 (login_devices.id)',
    session_no INT NOT NULL COMMENT '알람을 맡길 때의 login_devices.session_no',
    confirmed_revision BIGINT NOT NULL COMMENT '이 번호까지 받은 근무로 알람을 맞췄다',
    confirmed_at DATETIME(6) NOT NULL COMMENT '마지막으로 알람을 맡긴 때',
    check_json VARCHAR(2000) NULL COMMENT '알람을 울릴 수 있는지 폰이 살핀 결과. 태블릿에 그대로 보여 준다',
    unconfirmed_since DATETIME(6) NULL COMMENT '바뀐 근무를 폰이 모르는 것을 저녁에 처음 본 때. 알람을 맡기면 비운다',
    reminded_on DATE NULL COMMENT '알람을 확인하지 못했다고 마지막으로 알린 날',
    reminder_count INT NOT NULL COMMENT '폰이 답하지 않는 동안 잇따라 알린 횟수',
    silent_since DATETIME(6) NULL COMMENT '출근 전에 울린 알람에 답이 없었던 때. 폰에서 소식이 오면 비운다',
    PRIMARY KEY (user_id),
    INDEX idx_wake_phones_login_device (login_device_id),
    CONSTRAINT fk_wake_phones_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_wake_phones_login_device FOREIGN KEY (login_device_id) REFERENCES login_devices (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE wake_alarms (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '알람을 맡긴 사람 (wake_phones.user_id)',
    duty_date DATE NOT NULL COMMENT '어느 근무 때문에 울리는지. 근무를 시작하는 날이다',
    kind VARCHAR(20) NOT NULL COMMENT 'WAKE(출근 전), NAP(나이트 전 낮잠), AFTER_NIGHT(나이트 뒤)',
    rings_at DATETIME(6) NOT NULL,
    awake_at DATETIME(6) NULL COMMENT '일어났다고 답한 때',
    checked_at DATETIME(6) NULL COMMENT '답이 없어 살핀 때. 한 번만 살핀다',
    alerted_helper_id BIGINT NULL COMMENT '답이 없다고 알려 준 사람 (users.id)',
    rang_tablet BIT(1) NOT NULL COMMENT '태블릿을 대신 울렸다',
    nudged_at DATETIME(6) NULL COMMENT '같이 일어나는 사람이 마지막으로 깨운 때',
    PRIMARY KEY (id),
    UNIQUE KEY uk_wake_alarms_user_date_kind (user_id, duty_date, kind),
    INDEX idx_wake_alarms_rings_at (rings_at),
    CONSTRAINT fk_wake_alarms_phone FOREIGN KEY (user_id) REFERENCES wake_phones (user_id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE wake_helpers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '깨워 달라고 한 사람',
    helper_id BIGINT NULL COMMENT '부탁을 받은 사람. 탈퇴했으면 NULL',
    requested_at DATETIME(6) NOT NULL,
    released_at DATETIME(6) NULL COMMENT '부탁을 거둔 때. 비어 있으면 지금 이 사람에게 부탁해 두었다',
    accepted_at DATETIME(6) NULL COMMENT '깨워 주기로 한 때',
    declined_at DATETIME(6) NULL COMMENT '거절한 때. 30일 동안은 다시 부탁해도 보이지 않는다',
    notified_at DATETIME(6) NULL COMMENT '부탁을 받았다고 마지막으로 알린 때',
    PRIMARY KEY (id),
    UNIQUE KEY uk_wake_helpers_pair (user_id, helper_id),
    INDEX idx_wake_helpers_helper (helper_id),
    CONSTRAINT fk_wake_helpers_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_wake_helpers_helper FOREIGN KEY (helper_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
