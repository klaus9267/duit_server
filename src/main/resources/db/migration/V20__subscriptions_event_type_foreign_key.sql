-- subscriptions.event_type(유형 구독)을 VARCHAR 로 바꾸고 event_types 를 가리키는 외래키를 건다 (V19 에 이어).
-- 운영 데이터 확인(2026-12-20): V18 의 11개 코드와 NULL(유형 구독이 아닌 행)만 있다.
--
-- legacy_match: 옛 앱 방식의 유형 구독인지. 옛 앱에는 관리자가 추가한 유형의 행사가 대체 유형(event_types.legacy_code)으로
-- 보이므로, 이 구독은 대체 유형이 이 유형인 새 유형의 행사에도 울린다 (옛 앱으로 연수를 구독한 사람은 인턴십 행사 알림도 받는다).
-- 지금까지의 구독과 전환 중 이전 서버가 만드는 구독은 모두 옛 앱의 것이라 기본값이 1 이다. 새 클라이언트가 eventTypeCode 로 만든 구독은 0.
--
-- 세 변경을 한 문장으로 해서 표를 한 번만 다시 쓰고, 실패하면 아무것도 바뀌지 않는다 (MySQL 8 의 DDL 한 문장은 원자적이다).
-- 잠금을 10초 안에 못 얻어 실패하면 V19 처럼 flyway repair 뒤 다시 배포한다.
SET SESSION lock_wait_timeout = 10;

ALTER TABLE subscriptions
    MODIFY COLUMN event_type VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL,
    ADD COLUMN legacy_match BIT(1) NOT NULL DEFAULT b'1' COMMENT '옛 앱 방식의 유형 구독: 대체 유형이 이 유형인 새 유형의 행사에도 울린다',
    ADD CONSTRAINT fk_subscriptions_event_type FOREIGN KEY (event_type) REFERENCES event_types (code);

SET SESSION lock_wait_timeout = DEFAULT;
