-- 구독 알람의 사유와 아침으로 미룬 푸시
--
-- 1) alarms.subscription_label
--    알림을 울린 구독 대상 이름(키워드, 주최명, 회사명, 행사 유형명)을 알람에 남긴다.
--    앱이 "왜 받았는지" 를 서버와 같은 기준으로 보여 주고, 구독을 지운 뒤에도 사유가 남는다.
--    북마크 알람과 이 컬럼 이전의 구독 알람은 NULL 이다.
--
-- 2) alarms.push_pending
--    조용한 시간(21~8시)에 만든 구독 알람의 푸시를 아침으로 미뤄 두었다는 표시. 아침에 사용자당 한 건으로 보내고 지운다.
--    보낸 알람은 표시가 지워지므로 서버 두 대가 함께 돌거나 다시 돌아도 같은 알람을 두 번 보내지 않는다.
--    이전 버전 서버가 만든 알람은 FALSE 라, 그 서버가 밤에 바로 보낸 알람을 아침에 다시 보내지 않는다.
--
-- 끝에 붙이는 컬럼이라 MySQL 8 은 테이블을 다시 쓰지 않고(INSTANT) 바로 추가한다.
-- 한 문장이라 반만 적용된 채로 남지 않는다 (인덱스는 V10 으로 나눴다).
-- blue-green 전환 중 이전 버전 서버가 두 컬럼 없이 insert 해도 NULL·FALSE 로 남는다.
ALTER TABLE alarms
    ADD COLUMN subscription_label VARCHAR(100) NULL COMMENT '알림을 울린 구독 대상 이름',
    ADD COLUMN push_pending BIT NOT NULL DEFAULT 0 COMMENT '조용한 시간이라 아침으로 미룬 푸시';
