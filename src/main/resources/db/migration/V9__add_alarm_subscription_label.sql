-- 구독 알람의 사유와 아침 묶음 푸시
--
-- 1) alarms.subscription_label
--    알림을 울린 구독 대상 이름(키워드, 주최명, 회사명, 행사 유형명)을 알람에 남긴다.
--    앱이 "왜 받았는지" 를 서버와 같은 기준으로 보여 주고, 구독을 지운 뒤에도 사유가 남는다.
--    북마크 알람과 이 컬럼 이전의 구독 알람은 NULL 이다.
--    끝에 붙이는 NULL 컬럼이라 MySQL 8 은 테이블을 다시 쓰지 않고(INSTANT) 바로 추가한다.
--    blue-green 전환 중 이전 버전 서버가 이 컬럼 없이 insert 해도 NULL 로 남는다.
ALTER TABLE alarms
    ADD COLUMN subscription_label VARCHAR(100) NULL COMMENT '알림을 울린 구독 대상 이름';

-- 2) 조용한 시간(21~8시)에 만든 구독 알람을 아침 8시에 묶어 보낸다. 생성 시각 범위로 찾는다.
--    InnoDB 온라인 DDL 이라 만드는 동안에도 쓰기가 막히지 않는다.
CREATE INDEX idx_alarms_created_at ON alarms (created_at);
