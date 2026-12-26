-- 올린 사람만 볼 수 있는 작은 그림 (domain.image): 디데이 사진, 내 소품.
--
-- private_images: 내용의 SHA-256 이 이름이다. 한 장이 수십 KB 이고, 본문은 행 밖에 저장돼 그림을 읽지 않는 조회에는 부담이 없다.
-- sync_documents.image_hash: 그 줄이 쓰는 그림. 아무 줄도 쓰지 않는 그림은 last_used_at 에서 7일 뒤에 지운다.
--   새 칸은 비어 있어도 되므로 이전 버전 서버의 insert 를 막지 않는다.
CREATE TABLE private_images (
    user_id BIGINT NOT NULL,
    image_hash VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '내용의 SHA-256 (소문자 16진수)',
    content MEDIUMBLOB NOT NULL COMMENT 'webp',
    last_used_at DATETIME(6) NOT NULL COMMENT '마지막으로 올렸거나, 쓰기 시작했거나, 그만 쓴 시각',
    PRIMARY KEY (user_id, image_hash),
    CONSTRAINT fk_private_images_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE sync_documents
    ADD COLUMN image_hash VARCHAR(64) COLLATE utf8mb4_bin NULL COMMENT '이 줄이 쓰는 그림 (private_images)';
