-- 근무표 (domain.duty). 두 테이블 모두 기기끼리 맞춘다 (revision ~ deleted 의 뜻은 V27).
--
-- duty_types: 회원마다 쓰는 근무 종류. 글자와 시간이 병동마다 다르다. 글자를 바꿔도 지난 근무표가 이어지게 ID 를 따로 둔다.
--   ID 는 대소문자를 구분한다 (D 와 d 는 다른 종류).
-- duty_days: 회원의 하루에 한 행. 날짜는 근무를 시작한 날이다. type_id 는 duty_types.type_id 인데, 앱이 하루를 먼저 보내거나
--   고치지 않은 기본 종류(D, E, N 등)는 보내지 않을 수 있어 외래키를 두지 않는다.
-- 급여와 시급은 폰에서만 계산하므로 금액을 담는 칸은 만들지 않는다.
CREATE TABLE duty_types (
    user_id BIGINT NOT NULL,
    type_id VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    letter VARCHAR(16) NOT NULL COMMENT '달력 칸에 보이는 글자',
    name VARCHAR(50) NOT NULL,
    kind VARCHAR(20) NOT NULL COMMENT 'DAY, EVENING, NIGHT, EDUCATION, OFF, LEAVE, CALL, UNKNOWN',
    start_minute INT NULL COMMENT '시작 시각 (0시부터 센 분)',
    end_minute INT NULL COMMENT '끝나는 시각. 시작보다 이르면 다음 날',
    leave_quarters INT NOT NULL COMMENT '연차에서 빠지는 양. 하루 4, 반차 2, 반반차 1',
    sleep_leave_nights INT NULL COMMENT '수면휴가가 생기는 한 달 나이트 수',
    emergency_off BIT(1) NOT NULL,
    counts_whole_standby BIT(1) NOT NULL COMMENT '대기 시간을 모두 근무로 센다',
    archived BIT(1) NOT NULL COMMENT '더 쓰지 않아 목록에서 뺐다',
    sort_order INT NOT NULL,
    revision BIGINT NOT NULL,
    changed_at BIGINT NOT NULL,
    changed_by BIGINT NULL,
    deleted BIT(1) NOT NULL,
    PRIMARY KEY (user_id, type_id),
    INDEX idx_duty_types_user_revision (user_id, revision),
    CONSTRAINT fk_duty_types_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE duty_days (
    user_id BIGINT NOT NULL,
    duty_date DATE NOT NULL,
    type_id VARCHAR(16) COLLATE utf8mb4_bin NULL COMMENT '근무 종류. 희망 오프만 낸 날은 NULL',
    overtime_minutes INT NULL COMMENT '더 일한 시간. NULL 은 아직 적지 않음, 0 은 제때 퇴근',
    meal_skipped BIT(1) NOT NULL,
    wished_off BIT(1) NOT NULL COMMENT '희망 오프를 낸 날',
    call_outs VARCHAR(100) NULL COMMENT '대기하다 불려 나간 시간. 1130-1210,1300-1390 (0시부터 센 분)',
    revision BIGINT NOT NULL,
    changed_at BIGINT NOT NULL,
    changed_by BIGINT NULL,
    deleted BIT(1) NOT NULL,
    PRIMARY KEY (user_id, duty_date),
    INDEX idx_duty_days_user_revision (user_id, revision),
    CONSTRAINT fk_duty_days_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
