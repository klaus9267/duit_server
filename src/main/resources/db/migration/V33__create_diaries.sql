-- 잠근 일지 (domain.diary). 폰이 잠근 글을 맡아 두었다가 그 사람의 다른 기기에 전해 준다.
-- 서버는 글을 풀 수 없고, 아는 것은 몇 장인지와 언제 저장했는지뿐이다. 어느 날의 일지인지를 담는 칸은 만들지 않는다.
--
-- diary_vaults: "다른 기기에서도 보기" 를 켠 회원마다 한 행. 끄면 일지·사진과 함께 지운다.
--   password_*, recovery_*: 비밀번호와 복구 코드로 각각 감싼 일지 열쇠. 폰이 푸는 데 쓰는 값이라 받은 그대로 돌려준다.
--   revision 은 장이 바뀔 때마다 1씩 오르고, 기기는 마지막으로 받은 번호 뒤의 장만 가져간다.
--   epoch 은 이 번호들이 어느 때의 것인지다. 백업에서 되살렸으면 서버를 켜기 전에
--   UPDATE diary_vaults SET epoch = UNIX_TIMESTAMP(NOW(3)) * 1000 으로 바꾼다. 그러면 기기들이 처음부터 다시 맞춘다.
--   1을 더하면 같은 백업에서 두 번 되살렸을 때 앞의 번호와 섞여, 보지 못한 글을 덮어쓸 수 있다.
-- diary_entries: 하루의 일지 한 장. 지워도 행을 남겨 다른 기기에 알린다.
--   version 은 이 장을 몇 번째 고친 것인지다. 받아 본 version 과 다르면 덮어쓰지 않는다.
-- diary_photos: 일지에 붙인 사진을 폰이 잠근 것. 암호문의 SHA-256 이 이름이다. 어느 장도 쓰지 않으면 하루 뒤에 지운다.
-- login_devices.diary_vault_id: 그 기기에서 연 일지. 지금 것(diary_vaults.vault_id)과 같을 때만 열려 있다.
--   비어 있어도 되는 칸이라 이전 버전 서버의 insert 를 막지 않는다.
CREATE TABLE diary_vaults (
    user_id BIGINT NOT NULL,
    vault_id VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '앱이 켤 때 만든 임의의 값. 새로 켜면 바뀐다',
    key_version INT NOT NULL COMMENT '감싼 열쇠를 바꿀 때마다 1씩 오른다',
    password_salt VARBINARY(64) NOT NULL,
    password_memory_kib INT NOT NULL,
    password_iterations INT NOT NULL,
    password_parallelism INT NOT NULL,
    password_wrapped_key VARBINARY(128) NOT NULL,
    recovery_salt VARBINARY(64) NOT NULL,
    recovery_memory_kib INT NOT NULL,
    recovery_iterations INT NOT NULL,
    recovery_parallelism INT NOT NULL,
    recovery_wrapped_key VARBINARY(128) NOT NULL,
    epoch BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    last_saved_at DATETIME(6) NULL COMMENT '마지막으로 장을 저장한 시각',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_diary_vaults_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE diary_entries (
    user_id BIGINT NOT NULL,
    entry_id VARCHAR(43) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '앱이 일지 열쇠로 만든 값. 서버에는 뜻 없는 글자다',
    version INT NOT NULL,
    revision BIGINT NOT NULL,
    body MEDIUMBLOB NULL COMMENT '폰이 잠근 글. 지웠으면 NULL',
    photo_hash VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '이 장에 붙인 사진 (diary_photos)',
    saved_at DATETIME(6) NOT NULL,
    deleted BIT(1) NOT NULL,
    PRIMARY KEY (user_id, entry_id),
    -- deleted 까지 넣어 장 수를 셀 때 본문이 든 행을 읽지 않는다
    INDEX idx_diary_entries_user_revision (user_id, revision, deleted),
    INDEX idx_diary_entries_user_photo (user_id, photo_hash),
    CONSTRAINT fk_diary_entries_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE diary_photos (
    user_id BIGINT NOT NULL,
    photo_hash VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '암호문의 SHA-256 (소문자 16진수)',
    content MEDIUMBLOB NOT NULL COMMENT '폰이 잠근 사진',
    uploaded_at DATETIME(6) NOT NULL COMMENT '마지막으로 올렸거나 장에 붙이거나 뗀 시각',
    PRIMARY KEY (user_id, photo_hash),
    CONSTRAINT fk_diary_photos_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE login_devices
    ADD COLUMN diary_vault_id VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '이 기기에서 연 일지 (diary_vaults.vault_id)';
