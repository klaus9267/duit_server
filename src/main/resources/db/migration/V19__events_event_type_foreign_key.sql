-- events.event_type 을 ENUM 에서 VARCHAR 로 바꾸고 event_types 를 가리키는 외래키를 건다 (V18 에 이어).
-- 운영 데이터 확인(2026-12-20): events.event_type 은 NULL 이 없고 V18 의 11개 코드만 쓴다.
--
-- 표를 다시 쓰는 동안 메타데이터 잠금을 잡는다. 이전 서버의 긴 트랜잭션이 events 를 붙잡고 있으면 10초 만에 실패해서,
-- 뒤에 오는 행사 조회가 ALTER 뒤에 줄 서지 않게 한다 (MySQL 기본값은 1년).
-- ALTER 한 문장은 실패하면 아무것도 바꾸지 않는다. 그때는 flyway_schema_history 의 실패 기록을 지우고(flyway repair) 다시 배포한다
-- (새 컨테이너가 뜨지 못해 이전 서버가 그대로 서비스한다).
SET SESSION lock_wait_timeout = 10;

-- 표를 한 번만 다시 쓰도록 형 변경과 외래키를 한 문장으로 (외래키가 event_type 인덱스도 만든다: 유형 필터·유형별 행사 수)
ALTER TABLE events
    MODIFY COLUMN event_type VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
    ADD CONSTRAINT fk_events_event_type FOREIGN KEY (event_type) REFERENCES event_types (code);

-- 커넥션 풀로 돌아가는 연결의 설정을 서버 기본값으로 되돌린다
SET SESSION lock_wait_timeout = DEFAULT;
