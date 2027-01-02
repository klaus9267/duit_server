-- 병동 근무표에 적혀 있지만 듀잇에 들어오지 않은 사람 (domain.ward, rules/ward.md).
--
-- ward_opt_outs: 근무표에서 빼 달라고 한 사람. ward_people.name_hash 와 같은 값만 두고, 그 이름이 다시 올라와도 저장하지 않는다.
CREATE TABLE ward_opt_outs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ward_id BIGINT NOT NULL,
    name_hash VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ward_opt_outs_name (ward_id, name_hash),
    CONSTRAINT fk_ward_opt_outs_ward FOREIGN KEY (ward_id) REFERENCES wards (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

-- 들어오지 않은 사람의 줄에 이미 적힌 병가 같은 것을 무슨 휴가인지 모르는 휴가(~leave)로 바꾼다. 새 줄은 WardRoster.withoutReasons 가 같은 규칙으로 바꾼다.
-- 이전 버전 서버는 ~leave 를 모르는 종류로 보고 그날을 비워 보인다. 전환하는 몇 분과 이전 이미지로 되돌렸을 때뿐이다.
UPDATE ward_roster_rows r
    JOIN (
        SELECT day.row_id,
               GROUP_CONCAT(
                   CASE
                       WHEN day.kind = 'LEAVE' AND day.leave_quarters NOT BETWEEN 1 AND 3 THEN '~leave'
                       WHEN day.kind = 'OFF' AND day.type_id NOT IN ('O', 'em') THEN 'O'
                       ELSE day.type_id
                   END
                   ORDER BY day.day_of_month SEPARATOR ','
               ) AS duties
        FROM (
            SELECT own.id AS row_id,
                   cell.day_of_month,
                   cell.type_id,
                   COALESCE(
                       JSON_UNQUOTE(JSON_EXTRACT(roster.types, CONCAT('$."', cell.type_id, '".kind'))),
                       CASE WHEN cell.type_id IN ('V', 'hf', 'sl', 'sk') THEN 'LEAVE' ELSE '' END
                   ) AS kind,
                   COALESCE(
                       CAST(JSON_UNQUOTE(JSON_EXTRACT(roster.types, CONCAT('$."', cell.type_id, '".leaveQuarters'))) AS SIGNED),
                       CASE WHEN cell.type_id = 'hf' THEN 2 ELSE 0 END
                   ) AS leave_quarters
            FROM ward_roster_rows own
                JOIN ward_people person ON person.id = own.person_id AND person.member_id IS NULL
                JOIN ward_rosters roster ON roster.id = own.roster_id
                JOIN JSON_TABLE(
                    CONCAT('["', REPLACE(own.duties, ',', '","'), '"]'),
                    '$[*]' COLUMNS (day_of_month FOR ORDINALITY, type_id VARCHAR(16) COLLATE utf8mb4_bin PATH '$')
                ) cell
        ) day
        GROUP BY day.row_id
    ) hidden ON hidden.row_id = r.id
SET r.duties = hidden.duties;
