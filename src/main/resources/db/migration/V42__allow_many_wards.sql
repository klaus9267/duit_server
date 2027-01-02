-- 한 사람이 병동 여러 곳에 들어간다. 같은 병동에는 한 번만 들어간다.
-- user_id 의 외래키가 쓰는 인덱스라, 새것을 만든 뒤에 지운다.
ALTER TABLE ward_members ADD UNIQUE KEY uk_ward_members_user_ward (user_id, ward_id);
ALTER TABLE ward_members DROP INDEX uk_ward_members_user;
