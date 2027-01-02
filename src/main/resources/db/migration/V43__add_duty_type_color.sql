-- 근무 종류에 본인이 고른 색. 색은 앱 안에 있는 것이라 이름만 저장한다 (속지·무늬와 같다).
ALTER TABLE duty_types ADD COLUMN color VARCHAR(32) NULL COMMENT '고른 색의 이름. NULL 은 근무의 뜻을 따르는 색';
