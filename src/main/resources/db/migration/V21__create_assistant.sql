-- AI 비서 (domain.assistant, rules/assistant.md)
--
-- assistant_threads       사용자 한 명의 대화 (사용자당 한 행). 오래된 차례를 접은 요약과, 한 사용자가 두 차례를 동시에 돌리지 못하게 잡는 잠금.
-- assistant_turns         대화의 한 차례 (질문 하나와 그 응답 전부). messages_json 은 다음 프롬프트에 다시 넣을 모델 형식 메시지,
--                         parts_json 은 화면에 그릴 조각(글·위젯). 같은 client_message_id 로 다시 보내면 새 차례를 만들지 않는다.
-- assistant_memories      비서가 기억하는 사용자에 대한 사실 한 줄. 사용자가 보고 지울 수 있다.
-- assistant_daily_usages  사용자별 하루 질문 수·비용 (한국 날짜). 질문 전에 조건부 UPDATE 로 한 건을 예약한다.
-- assistant_daily_budgets 서비스 전체의 하루 비용. 하루·한 달 상한을 넘으면 질문을 받지 않는다.
-- assistant_actions       위젯 버튼이 서버에서 할 일 (북마크·구독). 모델이 아니라 서버가 만들고, 그 사용자가 눌렀을 때만 한 번 실행한다.
-- assistant_controls      운영 스위치 한 행 (관리자 중지, 공급자 예산 초과로 잠시 쉼).
--
-- 사용자의 행은 모두 회원 탈퇴 시 DB 외래키(ON DELETE CASCADE)로 함께 지운다.
-- 새 테이블만 만들므로 blue-green 전환 중 이전 버전 서버는 영향이 없다.
CREATE TABLE assistant_threads (
    id                      BIGINT      NOT NULL AUTO_INCREMENT,
    user_id                 BIGINT      NOT NULL,
    summary                 TEXT        NULL COMMENT '요약에 접힌 오래된 대화',
    summary_through_turn_id BIGINT      NULL COMMENT '이 차례까지 요약에 접혔다',
    summary_tokens          INT         NOT NULL DEFAULT 0,
    compaction_count        INT         NOT NULL DEFAULT 0,
    memory_enabled          BIT(1)      NOT NULL DEFAULT b'1',
    active_run_token        VARCHAR(36) NULL COMMENT '돌고 있는 차례의 잠금',
    active_run_started_at   DATETIME(6) NULL COMMENT '잠금을 잡거나 늦춘 때. 오래되면 버려진 잠금으로 보고 가져온다',
    created_at              DATETIME(6) NOT NULL,
    updated_at              DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_assistant_threads_user UNIQUE (user_id),
    CONSTRAINT fk_assistant_threads_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE assistant_turns (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    user_id           BIGINT       NOT NULL,
    client_message_id VARCHAR(64)  NOT NULL,
    user_text         TEXT         NOT NULL,
    context_json      TEXT         NULL COMMENT '질문할 때 보던 화면',
    status            VARCHAR(20)  NOT NULL COMMENT 'RUNNING, COMPLETED, FAILED, INTERRUPTED, CANCELLED',
    messages_json     MEDIUMTEXT   NULL COMMENT '다음 프롬프트에 다시 넣을 모델 형식 메시지 (생각 포함, 클라이언트에 주지 않는다)',
    parts_json        MEDIUMTEXT   NULL COMMENT '화면에 그릴 조각 (글·위젯·안내)',
    token_estimate    INT          NOT NULL DEFAULT 0,
    model_calls       INT          NOT NULL DEFAULT 0,
    prompt_tokens     BIGINT       NOT NULL DEFAULT 0,
    cached_tokens     BIGINT       NOT NULL DEFAULT 0,
    completion_tokens BIGINT       NOT NULL DEFAULT 0,
    cost_micros       BIGINT       NOT NULL DEFAULT 0 COMMENT 'USD × 1,000,000',
    error_code        VARCHAR(40)  NULL,
    feedback          VARCHAR(10)  NULL COMMENT 'UP, DOWN',
    feedback_reason   VARCHAR(300) NULL,
    created_at        DATETIME(6)  NOT NULL,
    completed_at      DATETIME(6)  NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_assistant_turns_user_client_message UNIQUE (user_id, client_message_id),
    INDEX idx_assistant_turns_user_id (user_id, id),
    INDEX idx_assistant_turns_status_created (status, created_at),
    CONSTRAINT fk_assistant_turns_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE assistant_memories (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    category   VARCHAR(20)  NOT NULL COMMENT 'PROFILE, PREFERENCE, GOAL, SITUATION, INSTRUCTION',
    content    VARCHAR(300) NOT NULL,
    source     VARCHAR(20)  NOT NULL COMMENT 'USER: 사용자가 기억해 달라고 했다, AGENT: 대화에서 알아냈다, COMPACTION: 압축하며 남겼다',
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_assistant_memories_user (user_id, id),
    CONSTRAINT fk_assistant_memories_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE assistant_daily_usages (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    user_id           BIGINT NOT NULL,
    usage_date        DATE   NOT NULL COMMENT '한국 날짜',
    message_count     INT    NOT NULL DEFAULT 0,
    cost_micros       BIGINT NOT NULL DEFAULT 0 COMMENT 'USD × 1,000,000',
    prompt_tokens     BIGINT NOT NULL DEFAULT 0,
    completion_tokens BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_assistant_daily_usages_user_date UNIQUE (user_id, usage_date),
    CONSTRAINT fk_assistant_daily_usages_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE assistant_daily_budgets (
    usage_date        DATE   NOT NULL COMMENT '한국 날짜',
    message_count     INT    NOT NULL DEFAULT 0,
    model_calls       INT    NOT NULL DEFAULT 0,
    cost_micros       BIGINT NOT NULL DEFAULT 0 COMMENT 'USD × 1,000,000 (압축 같은 내부 호출 포함)',
    prompt_tokens     BIGINT NOT NULL DEFAULT 0,
    cached_tokens     BIGINT NOT NULL DEFAULT 0,
    completion_tokens BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (usage_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE assistant_actions (
    id             VARCHAR(32)   NOT NULL COMMENT '추측할 수 없는 임의 ID',
    user_id        BIGINT        NOT NULL,
    turn_id        BIGINT        NULL,
    type           VARCHAR(20)   NOT NULL COMMENT 'BOOKMARK_ADD, BOOKMARK_REMOVE, SUBSCRIBE, UNSUBSCRIBE',
    target         VARCHAR(40)   NULL COMMENT '대상 (job:123)',
    params_json    VARCHAR(1000) NULL,
    label          VARCHAR(60)   NOT NULL,
    status         VARCHAR(20)   NOT NULL COMMENT 'PENDING, DONE, FAILED',
    result_message VARCHAR(200)  NULL,
    expires_at     DATETIME(6)   NOT NULL,
    created_at     DATETIME(6)   NOT NULL,
    completed_at   DATETIME(6)   NULL,
    PRIMARY KEY (id),
    INDEX idx_assistant_actions_user_created (user_id, created_at),
    INDEX idx_assistant_actions_expires (expires_at),
    CONSTRAINT fk_assistant_actions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE assistant_controls (
    name                   VARCHAR(20)  NOT NULL,
    paused                 BIT(1)       NOT NULL DEFAULT b'0',
    pause_message          VARCHAR(200) NULL COMMENT '멈춘 동안 사용자에게 보일 말. 비면 기본 문구',
    provider_blocked_until DATETIME(6)  NULL COMMENT '공급자가 예산 초과·잔액 부족을 알려 이때까지 쉰다',
    provider_block_reason  VARCHAR(60)  NULL,
    updated_by             VARCHAR(60)  NULL,
    updated_at             DATETIME(6)  NOT NULL,
    PRIMARY KEY (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO assistant_controls (name, paused, updated_at) VALUES ('global', b'0', NOW(6));
