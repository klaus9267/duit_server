-- 듀잇 플러스와 세지 않는 질문 (domain.assistant, rules/assistant.md "비용과 한도").
--
-- 둘 다 기본값이 있어, blue-green 전환 중 이전 버전 서버가 새 열을 모르고 넣어도 된다.
ALTER TABLE assistant_daily_usages
    ADD COLUMN uncounted_count INT NOT NULL DEFAULT 0 COMMENT '답을 주지 못해 message_count 에서 뺀 질문 수';

ALTER TABLE assistant_daily_budgets
    ADD COLUMN plus_cost_micros BIGINT NOT NULL DEFAULT 0 COMMENT 'cost_micros 가운데 듀잇 플러스가 쓴 비용. 서비스 전체 상한에는 세지 않는다';
