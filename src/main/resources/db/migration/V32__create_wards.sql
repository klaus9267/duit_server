-- 병동 (domain.ward). 같은 근무표를 보는 사람들이 이름과 근무를 함께 본다. 한 사람은 한 병동에만 들어간다.
--
-- wards: 병동. name_key 는 빈칸과 대소문자를 뺀 병원·병동 이름으로, 같은 병동이 둘 생기지 않게 한다.
--   오래 혼자 있던 병동은 새로 만드는 사람에게 이름을 내주고 NULL 이 된다. 병동을 바꾸는 요청은 이 행을 먼저 잠근다.
-- ward_members: 들어온 사람. 앱은 회원 번호 대신 이 행의 id 로 사람을 가리킨다.
-- ward_people: 근무표에 적힌 사람. 가린 이름(강○린)과, 같은 사람인지 볼 때만 쓰는 되돌릴 수 없는 값만 둔다.
--   온전한 이름은 어디에도 저장하지 않는다. member_id 는 그 사람으로 들어온 회원이다.
-- ward_join_requests: 들어가고 싶다고 한 것. 거두거나 거절해도 행이 남아, 다시 요청할 때 알림이 되풀이되지 않게 한다.
-- ward_rosters, ward_roster_rows: 병동의 한 달 근무표와 사람마다의 줄. 사진은 서버에 오지 않는다.
-- ward_roster_fills: 회원의 한 달 달력을 근무표에 맞춰야 한다는 표시. 맞추면 지운다.
-- duty_days.roster_type_id: 병동 근무표가 넣어 준 근무. type_id 와 다르면 사람이 고친 날이라, 새 근무표가 올라와도 그대로 둔다.
CREATE TABLE wards (
    id BIGINT NOT NULL AUTO_INCREMENT,
    hospital VARCHAR(40) NOT NULL,
    name VARCHAR(20) NOT NULL,
    name_key VARCHAR(61) NULL,
    approval_required BIT(1) NOT NULL COMMENT '초대를 받은 사람도 병동을 맡은 사람이 확인한다',
    open_upload BIT(1) NOT NULL COMMENT '누구나 근무표를 올린다. 0 이면 병동을 맡은 사람과 맡긴 사람만',
    invite_code VARCHAR(6) COLLATE utf8mb4_bin NOT NULL COMMENT '불러 주는 초대 코드',
    invite_token VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT '초대 링크와 QR 에 들어가는 추측할 수 없는 값',
    invite_expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wards_name_key (name_key),
    UNIQUE KEY uk_wards_invite_code (invite_code),
    UNIQUE KEY uk_wards_invite_token (invite_token)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ward_members (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ward_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    name VARCHAR(20) NOT NULL COMMENT '병동에서 보이는 이름. 본인이 넣은 것',
    visibility VARCHAR(20) NOT NULL COMMENT '내 근무를 언제부터 보여 줄지. JOINED_MONTH, TODAY, ALL',
    owner BIT(1) NOT NULL COMMENT '병동을 맡은 사람',
    uploader BIT(1) NOT NULL COMMENT '근무표를 올려도 된다고 맡긴 사람',
    roster_alarm BIT(1) NOT NULL COMMENT '새 근무표가 올라오면 알린다',
    joined_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ward_members_user (user_id),
    INDEX idx_ward_members_ward (ward_id),
    CONSTRAINT fk_ward_members_ward FOREIGN KEY (ward_id) REFERENCES wards (id) ON DELETE CASCADE,
    CONSTRAINT fk_ward_members_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ward_people (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ward_id BIGINT NOT NULL,
    masked_name VARCHAR(20) NOT NULL,
    name_hash VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '서버의 비밀 키로 만든 HMAC-SHA256 (소문자 16진수)',
    member_id BIGINT NULL COMMENT '아직 들어오지 않았으면 NULL',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ward_people_name (ward_id, name_hash),
    UNIQUE KEY uk_ward_people_member (member_id),
    CONSTRAINT fk_ward_people_ward FOREIGN KEY (ward_id) REFERENCES wards (id) ON DELETE CASCADE,
    CONSTRAINT fk_ward_people_member FOREIGN KEY (member_id) REFERENCES ward_members (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ward_join_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ward_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    name VARCHAR(20) NOT NULL COMMENT '들어가면 병동에서 보일 이름',
    visibility VARCHAR(20) NOT NULL COMMENT 'JOINED_MONTH, TODAY, ALL',
    invited BIT(1) NOT NULL COMMENT '0 이면 초대 없이 병동 이름으로 찾아와 요청했다',
    requested_at DATETIME(6) NOT NULL,
    status VARCHAR(20) NOT NULL COMMENT 'WAITING, DECLINED, CANCELLED',
    guarded BIT(1) NOT NULL COMMENT '거절했거나 내보낸 적이 있어, 다시 오면 언제나 확인을 거친다',
    notified_at DATETIME(6) NULL COMMENT '병동을 맡은 사람에게 마지막으로 알린 때',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ward_join_requests_user_ward (user_id, ward_id),
    INDEX idx_ward_join_requests_ward (ward_id),
    INDEX idx_ward_join_requests_requested (requested_at),
    CONSTRAINT fk_ward_join_requests_ward FOREIGN KEY (ward_id) REFERENCES wards (id) ON DELETE CASCADE,
    CONSTRAINT fk_ward_join_requests_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ward_rosters (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ward_id BIGINT NOT NULL,
    month_start DATE NOT NULL COMMENT '그 달의 1일',
    types TEXT NOT NULL COMMENT '근무표의 글자가 뜻하는 근무 (JSON, 근무 종류 ID 로 찾는다)',
    uploader_id BIGINT NULL COMMENT '마지막으로 올린 회원. 탈퇴했으면 NULL',
    uploaded_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ward_rosters_ward_month (ward_id, month_start),
    INDEX idx_ward_rosters_uploader (uploader_id),
    CONSTRAINT fk_ward_rosters_ward FOREIGN KEY (ward_id) REFERENCES wards (id) ON DELETE CASCADE,
    CONSTRAINT fk_ward_rosters_uploader FOREIGN KEY (uploader_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ward_roster_rows (
    id BIGINT NOT NULL AUTO_INCREMENT,
    roster_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    duties VARCHAR(527) NOT NULL COMMENT '1일부터의 근무 종류 ID 를 쉼표로 이은 것. 빈 날은 비운다',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ward_roster_rows_roster_person (roster_id, person_id),
    INDEX idx_ward_roster_rows_person (person_id),
    CONSTRAINT fk_ward_roster_rows_roster FOREIGN KEY (roster_id) REFERENCES ward_rosters (id) ON DELETE CASCADE,
    CONSTRAINT fk_ward_roster_rows_person FOREIGN KEY (person_id) REFERENCES ward_people (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ward_roster_fills (
    user_id BIGINT NOT NULL,
    month_start DATE NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    request_count INT NOT NULL COMMENT '다시 남길 때마다 하나씩 는다. 맞추는 사이에 다시 남겼는지 이 값으로 안다',
    PRIMARY KEY (user_id, month_start),
    INDEX idx_ward_roster_fills_requested (requested_at),
    CONSTRAINT fk_ward_roster_fills_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE duty_days
    ADD COLUMN roster_type_id VARCHAR(16) COLLATE utf8mb4_bin NULL COMMENT '병동 근무표가 넣어 준 근무 종류';
