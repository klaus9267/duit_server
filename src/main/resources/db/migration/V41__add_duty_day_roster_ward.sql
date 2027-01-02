-- 근무를 채운 병동. 병동을 옮긴 사람의 달력에서, 전 병동이 채운 날을 새 병동 근무표의 빈칸이 지우지 않게 한다.
--
-- 외래키가 없다: 병동이 없어져도 그 병동이 채운 날이라는 것은 남아야 한다.
-- 있던 줄은 지금 들어가 있는 병동이 채운 것으로 보고, 병동에서 나간 사람의 줄은 이제 없는 병동(0)으로 둔다.
ALTER TABLE duty_days ADD COLUMN roster_ward_id BIGINT NULL COMMENT '근무표로 이날을 채운 병동';

UPDATE duty_days d
    LEFT JOIN ward_members m ON m.user_id = d.user_id
SET d.roster_ward_id = COALESCE(m.ward_id, 0)
WHERE d.roster_type_id IS NOT NULL;
