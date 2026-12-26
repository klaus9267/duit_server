-- 북마크한 행사·채용공고·봉사의 마감 알림 (domain.deadline)
--
-- deadline_alarm_settings            사용자마다 마감 며칠 전, 몇 시에 받을지. 행이 없는 사용자는 기본값(3일 전·하루 전, 아침 9시)이다.
-- deadline_alarm_runs                다 보낸 회차 (하루 세 번: 9·12·20시). 그 시각에 서버가 꺼져 있었으면 행이 없어, 켜진 뒤 그날 안에 보낸다.
-- job_postings.application_start_on  접수를 시작하는 날. 병원 채용 페이지 공고만 채운다 (다른 출처는 알려 주지 않는다).
-- alarms.title·body·link             알림함에 그대로 보여 줄 글과 눌렀을 때 열 곳. 가리키는 대상이 없는 알람은 이 글만으로 보여 준다.
--
-- 설정은 회원 탈퇴 시 DB 외래키(ON DELETE CASCADE)로 함께 지운다.
-- 새 테이블과 NULL 열만 더하므로 전환 중 이전 버전 서버의 insert 도 그대로 된다.
CREATE TABLE deadline_alarm_settings (
    user_id           BIGINT      NOT NULL,
    week_before       BIT(1)      NOT NULL COMMENT '마감 7일 전에 알림',
    three_days_before BIT(1)      NOT NULL COMMENT '마감 3일 전에 알림',
    day_before        BIT(1)      NOT NULL COMMENT '마감 하루 전에 알림',
    same_day          BIT(1)      NOT NULL COMMENT '마감 당일에 알림',
    alarm_hour        TINYINT     NOT NULL COMMENT '알리는 시각 (9, 12, 20)',
    application_start BIT(1)      NOT NULL COMMENT '접수를 시작하는 날 아침에 알림',
    posting_changed   BIT(1)      NOT NULL COMMENT '마감일이나 지원 자격이 바뀌면 알림',
    updated_at        DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_deadline_alarm_settings_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE deadline_alarm_runs (
    slot_at     DATETIME(6) NOT NULL COMMENT '회차 시각 (그날 9·12·20시)',
    finished_at DATETIME(6) NOT NULL,
    alarm_count INT         NOT NULL COMMENT '올린 알람 수',
    PRIMARY KEY (slot_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE job_postings
    ADD COLUMN application_start_on DATE NULL COMMENT '접수를 시작하는 날 (모르면 NULL)';

ALTER TABLE alarms
    ADD COLUMN title VARCHAR(100) NULL COMMENT '알림함에 보여 줄 제목',
    ADD COLUMN body VARCHAR(300) NULL COMMENT '알림함에 보여 줄 내용',
    ADD COLUMN link VARCHAR(200) NULL COMMENT '눌렀을 때 앱에서 열 곳';
