-- 캘린더 앱에 넣어 두는 구독 주소. 폰 캘린더를 보지 않는 앱이나 컴퓨터에서 내 근무나 북마크한 마감을 본다.
--
-- 한 사람에 하나이고, 닫으면 행을 지워 옛 주소가 다시 열리지 않는다.
CREATE TABLE calendar_feeds (
    user_id BIGINT NOT NULL,
    token VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT '주소에 들어가는 추측할 수 없는 값',
    content VARCHAR(10) NOT NULL COMMENT '주소에 들어가는 것. DUTY 근무, DEADLINE 북마크한 것의 마감',
    name_style VARCHAR(10) NOT NULL COMMENT '근무를 적는 법. NAME 나이트, LETTER N, HOURS 23–07',
    includes_days_off BIT(1) NOT NULL COMMENT '쉬는 날도 넣는다',
    timed BIT(1) NOT NULL COMMENT '1 이면 시각에 맞춰, 0 이면 하루 종일 일정으로 넣는다',
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_calendar_feeds_token (token),
    CONSTRAINT fk_calendar_feeds_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
