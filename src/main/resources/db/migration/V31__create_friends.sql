-- 친구 (domain.profile, domain.friend, domain.meetup, domain.report)와 근무 링크 (domain.duty.DutyLink)
--
-- public_profiles: 친구와 병동 사람에게 보이는 이름. 닉네임과 달리 겹쳐도 된다. 정하지 않았으면 NULL 이고 닉네임을 보여 준다.
--   사람과 사람 사이의 일을 바꾸는 요청은 관련된 사람들의 이 행을 번호 순서로 먼저 잠근다.
-- friendships: 친구 한 쌍이 두 행이다. 한 행은 user_id 의 친구 목록에 있는 friend_id 이고, shows_* 는 user_id 가 friend_id 에게 보여 주는 것이다.
--   앱은 회원 번호 대신 이 행의 id 로 친구를 가리킨다.
-- friend_groups, friend_group_members: 친구를 묶어 보는 그룹. 친구를 끊으면 그룹에서도 빠진다.
--   방에서 함께 친구가 된 사람들의 그룹은 같은 gathering_id 를 갖고, 서로 시작일(start_on)을 볼 수 있다.
-- friend_rooms, friend_room_members: 번호 하나로 여럿이 한꺼번에 친구가 되는 방. 10분 동안 열리고 다음 날 지운다.
-- nearby_people, nearby_presses: 지금 친구 추가 화면을 켜 둔 사람과, 근처 사람을 누른 것. 화면을 닫으면 지운다. 위치는 없다.
-- friend_links: 누르면 친구가 되는 링크와 QR, 쉬는 날만 보여 주는 링크. 지난 것은 매일 지운다.
-- friend_requests: 상대가 확인해야 하는 친구 요청. 거절은 보낸 사람에게 알리지 않는다.
-- meetups, meetup_guests: 친구에게 그날 볼지 물어본 것과 적어 둔 약속, 그 답. 친구를 끊으면 그 친구와의 것만 빠지고, 날짜가 지나면 지운다.
-- user_blocks, user_reports: 차단과 신고. 신고한 사람이 탈퇴해도 신고는 남는다.
-- duty_links: 앱 없이 내 근무를 보는 링크. 한 사람에 하나이고, 닫으면 행을 지워 옛 주소가 다시 열리지 않는다.
CREATE TABLE public_profiles (
    user_id BIGINT NOT NULL,
    name VARCHAR(20) NULL COMMENT '보이는 이름. NULL 이면 닉네임',
    PRIMARY KEY (user_id),
    CONSTRAINT fk_public_profiles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friendships (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    friend_id BIGINT NOT NULL,
    shows_duty BIT(1) NOT NULL COMMENT 'user 가 friend 에게 근무를 보여 준다',
    shows_days_off BIT(1) NOT NULL COMMENT '쉬는 날을 보여 준다',
    shows_sleep BIT(1) NOT NULL COMMENT '나이트 뒤 자는 시간을 보여 준다',
    shows_status BIT(1) NOT NULL COMMENT '지금 상태를 보여 준다',
    favorite BIT(1) NOT NULL,
    created_at DATETIME(6) NOT NULL COMMENT '친구가 된 때',
    PRIMARY KEY (id),
    UNIQUE KEY uk_friendships_user_friend (user_id, friend_id),
    INDEX idx_friendships_friend (friend_id),
    CONSTRAINT fk_friendships_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_friendships_friend FOREIGN KEY (friend_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friend_groups (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    name VARCHAR(50) NOT NULL,
    gathering_id BIGINT NULL COMMENT '함께 친구가 된 모임 (처음 만난 방의 id). 혼자 만든 그룹이면 NULL',
    start_on DATE NULL COMMENT '이 모임에 보여 주는 시작일(입사일)',
    PRIMARY KEY (id),
    UNIQUE KEY uk_friend_groups_gathering_user (gathering_id, user_id),
    INDEX idx_friend_groups_user (user_id),
    CONSTRAINT fk_friend_groups_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friend_group_members (
    group_id BIGINT NOT NULL,
    friendship_id BIGINT NOT NULL,
    PRIMARY KEY (group_id, friendship_id),
    INDEX idx_friend_group_members_friendship (friendship_id),
    CONSTRAINT fk_friend_group_members_group FOREIGN KEY (group_id) REFERENCES friend_groups (id) ON DELETE CASCADE,
    CONSTRAINT fk_friend_group_members_friendship FOREIGN KEY (friendship_id) REFERENCES friendships (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friend_links (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '링크를 만든 사람',
    token VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '주소에 들어가는 추측할 수 없는 값',
    kind VARCHAR(20) NOT NULL COMMENT 'QR, ONE(한 사람), MANY(여러 명), DAYS_OFF_ONE, DAYS_OFF_MANY(쉬는 날만)',
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    closed_at DATETIME(6) NULL COMMENT '주인이 닫았거나 한 사람용 링크로 친구가 된 때',
    viewer_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT 'DAYS_OFF_ONE 을 처음 연 브라우저. 그 뒤로는 여기서만 열린다',
    PRIMARY KEY (id),
    UNIQUE KEY uk_friend_links_token (token),
    INDEX idx_friend_links_user (user_id),
    INDEX idx_friend_links_expires (expires_at),
    CONSTRAINT fk_friend_links_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friend_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    requester_id BIGINT NOT NULL,
    receiver_id BIGINT NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    cancelled BIT(1) NOT NULL COMMENT '보낸 사람이 거뒀다',
    declined_at DATETIME(6) NULL COMMENT '받는 사람이 거절한 때. 보낸 사람에게는 알리지 않는다',
    notified_at DATETIME(6) NULL COMMENT '받는 사람에게 마지막으로 알린 때',
    PRIMARY KEY (id),
    UNIQUE KEY uk_friend_requests_pair (requester_id, receiver_id),
    INDEX idx_friend_requests_receiver (receiver_id),
    INDEX idx_friend_requests_requested (requested_at),
    CONSTRAINT fk_friend_requests_requester FOREIGN KEY (requester_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_friend_requests_receiver FOREIGN KEY (receiver_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friend_rooms (
    id BIGINT NOT NULL AUTO_INCREMENT,
    host_id BIGINT NOT NULL COMMENT '방을 연 사람',
    name VARCHAR(50) NOT NULL COMMENT '방 이름. 모두에게 생길 그룹의 이름',
    code VARCHAR(4) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '불러 주는 번호. 열려 있는 방끼리만 겹치지 않는다',
    token VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'QR 에 들어가는 추측할 수 없는 값',
    gathering_id BIGINT NULL COMMENT '이미 있는 모임에 더 부르는 방이면 그 모임. 새 모임이면 NULL',
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    closed_at DATETIME(6) NULL,
    completed BIT(1) NOT NULL COMMENT '모두 서로 친구가 됐다',
    PRIMARY KEY (id),
    UNIQUE KEY uk_friend_rooms_token (token),
    INDEX idx_friend_rooms_host (host_id),
    INDEX idx_friend_rooms_expires (expires_at),
    CONSTRAINT fk_friend_rooms_host FOREIGN KEY (host_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE friend_room_members (
    id BIGINT NOT NULL AUTO_INCREMENT,
    room_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_friend_room_members_room_user (room_id, user_id),
    INDEX idx_friend_room_members_user (user_id),
    CONSTRAINT fk_friend_room_members_room FOREIGN KEY (room_id) REFERENCES friend_rooms (id) ON DELETE CASCADE,
    CONSTRAINT fk_friend_room_members_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE nearby_people (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    code VARCHAR(8) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '폰이 블루투스로 알리는 번호. 몇 분마다 바뀐다',
    previous_code VARCHAR(8) CHARACTER SET ascii COLLATE ascii_bin NULL,
    code_issued_at DATETIME(6) NOT NULL,
    seen_at DATETIME(6) NOT NULL COMMENT '마지막으로 화면이 켜져 있다고 알린 때',
    PRIMARY KEY (id),
    UNIQUE KEY uk_nearby_people_user (user_id),
    INDEX idx_nearby_people_seen (seen_at),
    CONSTRAINT fk_nearby_people_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE nearby_presses (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '누른 사람',
    target_id BIGINT NOT NULL COMMENT '눌린 사람',
    pressed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_nearby_presses_user_target (user_id, target_id),
    INDEX idx_nearby_presses_target (target_id),
    INDEX idx_nearby_presses_pressed (pressed_at),
    CONSTRAINT fk_nearby_presses_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_nearby_presses_target FOREIGN KEY (target_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE meetups (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '물어본 사람',
    meet_on DATE NOT NULL,
    settled BIT(1) NOT NULL COMMENT '1 이면 만나기로 적어 둔 약속, 0 이면 볼지 물어본 것',
    free_from_minute INT NULL COMMENT '이 시각부터 빈다 (0시부터 센 분). 아침부터 비면 NULL',
    free_until_minute INT NULL COMMENT '이 시각 전까지 빈다. 밤까지 비면 NULL',
    PRIMARY KEY (id),
    UNIQUE KEY uk_meetups_user_date (user_id, meet_on),
    INDEX idx_meetups_date (meet_on),
    CONSTRAINT fk_meetups_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE meetup_guests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    meetup_id BIGINT NOT NULL,
    friendship_id BIGINT NOT NULL COMMENT '물어본 사람의 친구 목록에 있는 행',
    answer VARCHAR(20) NULL COMMENT 'YES, NO. 아직 답하지 않았으면 NULL',
    PRIMARY KEY (id),
    UNIQUE KEY uk_meetup_guests_meetup_friendship (meetup_id, friendship_id),
    INDEX idx_meetup_guests_friendship (friendship_id),
    CONSTRAINT fk_meetup_guests_meetup FOREIGN KEY (meetup_id) REFERENCES meetups (id) ON DELETE CASCADE,
    CONSTRAINT fk_meetup_guests_friendship FOREIGN KEY (friendship_id) REFERENCES friendships (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE user_blocks (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL COMMENT '차단한 사람',
    blocked_id BIGINT NOT NULL COMMENT '차단된 사람',
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_blocks_user_blocked (user_id, blocked_id),
    INDEX idx_user_blocks_blocked (blocked_id),
    CONSTRAINT fk_user_blocks_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_blocks_blocked FOREIGN KEY (blocked_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE user_reports (
    id BIGINT NOT NULL AUTO_INCREMENT,
    reporter_id BIGINT NULL COMMENT '신고한 사람. 탈퇴하면 NULL',
    reported_id BIGINT NOT NULL COMMENT '신고된 사람',
    reason VARCHAR(20) NOT NULL COMMENT 'OFFENSIVE_PROFILE, HARASSMENT, IMPERSONATION',
    reported_name VARCHAR(255) NOT NULL COMMENT '신고할 때 보인 이름',
    created_at DATETIME(6) NOT NULL,
    status VARCHAR(20) NOT NULL COMMENT 'RECEIVED, ACTION_TAKEN, NO_VIOLATION',
    handled_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    INDEX idx_user_reports_status (status, id),
    INDEX idx_user_reports_reporter (reporter_id),
    INDEX idx_user_reports_reported (reported_id),
    CONSTRAINT fk_user_reports_reporter FOREIGN KEY (reporter_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_user_reports_reported FOREIGN KEY (reported_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE duty_links (
    user_id BIGINT NOT NULL,
    token VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '주소에 들어가는 추측할 수 없는 값',
    hides_past BIT(1) NOT NULL COMMENT '1 이면 오늘부터, 0 이면 이번 달 1일부터 보인다',
    shows_sleep BIT(1) NOT NULL COMMENT '나이트 뒤 자는 시간도 보인다',
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_duty_links_token (token),
    CONSTRAINT fk_duty_links_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
