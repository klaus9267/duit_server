-- 한 사람의 여러 기기에서 바뀐 것을 맞추는 테이블 (domain.sync).
--
-- sync_states: 회원마다 한 행. 변경마다 revision 을 하나 올리고, 기기는 마지막으로 받은 번호 뒤의 것만 가져간다.
--   epoch 은 이 번호들이 어느 때의 것인지다. 백업에서 되살려 번호가 뒤로 갔으면
--   UPDATE sync_states SET epoch = UNIX_TIMESTAMP(NOW(3)) * 1000 으로 바꾼다. 그러면 기기들이 처음부터 다시 맞춘다.
-- sync_documents: 서버가 찾거나 계산하지 않고 전해 주기만 하는 값 (설정, 달마다 적는 것). 종류(collection)마다 담는 것이 다르다.
--
-- 맞추는 테이블이 함께 갖는 칸: revision 바뀐 순서, changed_at 사람이 바꾼 시각(epoch 밀리초),
--   changed_by 바꾼 기기(login_devices.id, 서버가 바꿨으면 NULL. 오래된 기기의 행은 지워지므로 외래키를 두지 않는다),
--   deleted 지웠는지 (다른 기기에 알려야 하므로 행을 남긴다)
CREATE TABLE sync_states (
    user_id BIGINT NOT NULL,
    epoch BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_sync_states_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE sync_documents (
    user_id BIGINT NOT NULL,
    collection VARCHAR(30) COLLATE utf8mb4_bin NOT NULL COMMENT '종류',
    item_key VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '종류 안에서 가리키는 값',
    body TEXT NOT NULL COMMENT 'JSON. 지웠으면 {}',
    revision BIGINT NOT NULL,
    changed_at BIGINT NOT NULL,
    changed_by BIGINT NULL,
    deleted BIT(1) NOT NULL,
    PRIMARY KEY (user_id, collection, item_key),
    INDEX idx_sync_documents_user_revision (user_id, revision),
    CONSTRAINT fk_sync_documents_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
