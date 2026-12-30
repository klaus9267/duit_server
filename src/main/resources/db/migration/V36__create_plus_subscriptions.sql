-- 듀잇 플러스 (domain.plus, rules/plus.md). 스토어에서 산 구독이나 운영자가 준 기간마다 한 행.
--
-- 지금 플러스를 쓰는지는 plus_until 만 보고 안다. 나머지는 스토어에 다시 묻고 앱에 보여 주는 데 쓴다.
-- 산 사람을 알아볼 값(이름, 이메일, 결제 수단)과 금액을 담는 칸은 만들지 않는다.
CREATE TABLE plus_subscriptions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    store VARCHAR(10) COLLATE utf8mb4_bin NOT NULL COMMENT 'APPLE, GOOGLE, GIFT(운영자가 줌)',
    purchase_key VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '구독이 이어지는 동안 바뀌지 않는 값. APPLE 은 원래 거래 번호, GOOGLE 은 구매 토큰의 SHA-256, GIFT 는 회원 ID',
    purchase_token VARCHAR(1000) COLLATE utf8mb4_bin NULL COMMENT 'GOOGLE 에 물을 때 쓰는 구매 토큰',
    created_at DATETIME(6) NOT NULL COMMENT '처음 등록한 때',
    moved_at DATETIME(6) NULL COMMENT '다른 회원에게서 옮겨 온 때. 하루에 한 번만 옮긴다',
    status VARCHAR(20) COLLATE utf8mb4_bin NOT NULL COMMENT 'ACTIVE, GRACE_PERIOD, ON_HOLD, ENDED',
    auto_renews BIT(1) NOT NULL,
    sandbox BIT(1) NOT NULL COMMENT '돈이 오가지 않는 시험 구매',
    expires_at DATETIME(6) NOT NULL COMMENT '이번에 결제한 기간이 끝나는 때',
    plus_until DATETIME(6) NOT NULL COMMENT '이때까지 플러스를 쓴다',
    daily_questions INT NOT NULL COMMENT '이번 기간을 결제할 때 약속한 하루 질문 수',
    checked_at DATETIME(6) NULL COMMENT '마지막으로 들은 답을 스토어에 물은 때',
    next_check_at DATETIME(6) NULL COMMENT '스토어에 다시 물을 때. NULL 이면 묻지 않는다',
    check_failures INT NOT NULL COMMENT '잇따라 답을 듣지 못한 횟수',
    PRIMARY KEY (id),
    UNIQUE KEY uk_plus_subscriptions_purchase (store, purchase_key),
    INDEX idx_plus_subscriptions_user (user_id, plus_until),
    INDEX idx_plus_subscriptions_next_check (next_check_at),
    CONSTRAINT fk_plus_subscriptions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
