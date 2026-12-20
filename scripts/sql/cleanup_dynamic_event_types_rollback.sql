-- restore_dynamic_event_types.sql 의 확인 쿼리를 본 뒤 실행한다. rollback_dynamic_event_types.sql 이 남긴 표를 지운다.
DROP TABLE IF EXISTS event_type_rollback_events;
DROP TABLE IF EXISTS event_type_rollback_subscriptions;
DROP TABLE IF EXISTS event_type_rollback_reinserted_types;
