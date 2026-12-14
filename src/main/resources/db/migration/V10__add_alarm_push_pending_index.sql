-- 아침 푸시가 미뤄 둔 알람(V9 의 alarms.push_pending)을 찾는 인덱스.
-- 대부분의 행이 0 이고 1 인 행은 밤사이 만든 알람뿐이라, 1 인 행만 바로 찾는다.
-- InnoDB 온라인 DDL 이라 만드는 동안에도 쓰기가 막히지 않는다.
-- V9 와 나눈 것은 각 단계가 한 문장이 되게 하려는 것이다. 이 단계가 실패해도 V9 는 끝난 채로 남아,
-- 스키마를 손으로 되돌릴 필요 없이 실패 기록만 정리(flyway repair)하고 다시 배포하면 된다.
CREATE INDEX idx_alarms_push_pending ON alarms (push_pending);
