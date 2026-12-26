-- 맞추는 테이블(V27)에서 사람이 바꾼 것과 서버가 고친 것(병동 근무표)을 가른다.
--
-- revision 은 누가 고쳤든 오르고, changed_* 세 칸은 사람이 마지막으로 바꾼 것만 적는다.
--   changed_revision 그때의 revision. revision 보다 작으면 그 뒤에 서버가 고쳤다. 0 은 사람이 바꾼 적이 없다
--   changed_at, changed_by 그 시각과 기기. 사람이 바꾼 적이 없으면 0 과 NULL
-- 두 기기의 변경이 겹쳤는지는 changed_revision 으로만 본다. 서버가 고친 것은 겹친 것으로 치지 않는다.
-- 이 테이블을 쓰는 앱이 아직 없어서 있던 줄은 채우지 않는다.
ALTER TABLE sync_documents ADD COLUMN changed_revision BIGINT NOT NULL DEFAULT 0 AFTER revision;
ALTER TABLE duty_days ADD COLUMN changed_revision BIGINT NOT NULL DEFAULT 0 AFTER revision;
ALTER TABLE duty_types ADD COLUMN changed_revision BIGINT NOT NULL DEFAULT 0 AFTER revision;
