-- 봉사 피드: DU-IT 봉사 행사 + 1365 자원봉사포털 + VMS 공고를 한 피드로 모은다 (domain.volunteer)
--
-- volunteer_postings      출처 공고 한 건 (1365 프로그램, VMS 모집글). 출처 + 출처 ID 로 한 행.
-- volunteer_programs      피드 카드. 같은 봉사의 회차(시리즈)와 출처 간 중복 공고를 한 카드로 묶는다.
--                         DU-IT 행사가 있으면 그 행사가 카드의 대표다 (event_id).
--                         피드 정렬·필터에 쓰는 값은 공고들로부터 계산해 이 행에 둔다 (VolunteerProgramAggregator).
-- volunteer_organizations 기관 (이름 정규화 키로 한 행). 기관 구독과 기관별 모집 이력에 쓴다.
-- volunteer_centers       VMS 센터 목록. VMS 공고의 지역·주소와 기관 종류(보건의료 등)를 채운다.
-- volunteer_enrichments   AI 요약. 기관 + 정규화한 본문의 해시(content_key)로 한 행이라 같은 본문의 회차는 한 번만 만든다.
-- volunteer_bookmarks     봉사 카드 북마크.
-- volunteer_sync_states   수집 작업별 마지막 실행 기록. 작업 주기를 이 기록으로 정해 재배포에도 주기가 유지된다.
-- scheduler_leases        여러 서버(blue-green 전환 중)가 같은 작업을 동시에 돌리지 않도록 잡는 임대.
-- external_api_daily_usages 외부 API 일일 호출 수. 부르기 전에 한도 안에서 한 건씩 예약한다.
--
-- alarms.volunteer_program_id, subscriptions 의 봉사 구독 열은 NULL 허용으로 더해
-- 전환 중 이전 버전 서버의 insert 가 그대로 동작한다.
CREATE TABLE volunteer_organizations (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    organization_key   VARCHAR(100) NOT NULL COMMENT '이름 정규화 키 (법인 접두어, 괄호, 공백, 기호 제거)',
    name               VARCHAR(200) NOT NULL,
    region             VARCHAR(20)  NULL,
    sigungu            VARCHAR(40)  NULL,
    open_program_count INT          NOT NULL DEFAULT 0 COMMENT '모집 중이거나 모집 예정인 카드 수',
    program_count      INT          NOT NULL DEFAULT 0,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_volunteer_organizations_key UNIQUE (organization_key),
    INDEX idx_volunteer_organizations_open (open_program_count)
);

CREATE TABLE volunteer_programs (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    organization_id     BIGINT       NOT NULL,
    event_id            BIGINT       NULL COMMENT 'DU-IT 행사. 있으면 카드의 대표',
    title               VARCHAR(300) NOT NULL,
    category            VARCHAR(30)  NOT NULL,
    category_override   VARCHAR(30)  NULL COMMENT '관리자가 정한 분류. 있으면 category 가 이 값을 따른다',
    status              VARCHAR(20)  NOT NULL COMMENT 'UPCOMING, OPEN, CLOSED',
    hidden              BIT(1)       NOT NULL DEFAULT b'0' COMMENT '관리자가 피드에서 뺀 카드',
    listed              BIT(1)       NOT NULL COMMENT '피드에 보이는 카드: 숨기지 않았고, 마감 전이고, 청소년 전용이 아니다',
    region              VARCHAR(20)  NULL,
    sigungu             VARCHAR(40)  NULL,
    place               VARCHAR(300) NULL,
    address             VARCHAR(300) NULL,
    latitude            DOUBLE       NULL,
    longitude           DOUBLE       NULL,
    location_precision  VARCHAR(20)  NULL COMMENT 'EXACT: 공고 좌표, DISTRICT: 같은 시군구 공고 좌표의 평균',
    recruit_start_date  DATE         NULL,
    recruit_end_date    DATE         NOT NULL COMMENT '가장 가까운 모집 마감일. 마감일이 없는 DU-IT 행사는 시작일, 끝내 모르면 9999-12-31 (정렬 맨 뒤, 응답에서는 null)',
    activity_start_date DATE         NULL,
    activity_end_date   DATE         NULL,
    weekdays            VARCHAR(7)   NULL COMMENT '활동 요일 월~일 (1/0). 모르면 NULL',
    time_slots          VARCHAR(3)   NULL COMMENT '오전·오후·저녁 (1/0). 모르면 NULL',
    online              BIT(1)       NOT NULL,
    license_required    BIT(1)       NOT NULL,
    student_only        BIT(1)       NOT NULL,
    youth_only          BIT(1)       NOT NULL,
    nurse_preferred     BIT(1)       NOT NULL,
    student_welcome     BIT(1)       NOT NULL,
    patient_contact     BIT(1)       NOT NULL,
    recruit_count       INT          NULL,
    applied_count       INT          NULL,
    open_posting_count  INT          NOT NULL,
    source_mask         INT          NOT NULL COMMENT '출처 비트: 1 DU-IT, 2 1365, 4 VMS',
    summary             VARCHAR(300) NULL COMMENT 'AI 한 줄 요약',
    thumbnail           TEXT         NULL COMMENT 'DU-IT 행사 포스터 (피드가 행사를 읽지 않게 옮겨 둔다)',
    first_posted_at     DATETIME(6)  NOT NULL,
    last_posted_at      DATETIME(6)  NOT NULL COMMENT '새 회차가 마지막으로 올라온 때 (최신순)',
    reopened_at         DATETIME(6)  NULL COMMENT '마감했다가 다시 모집을 시작한 때 (북마크 알림)',
    alerted_at          DATETIME(6)  NULL COMMENT '구독·북마크 알림을 처리한 때. NULL 이거나 다시 열린 뒤면 알림 대상',
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_volunteer_programs_event UNIQUE (event_id),
    INDEX idx_volunteer_programs_deadline (listed, recruit_end_date, id),
    INDEX idx_volunteer_programs_region_deadline (listed, region, recruit_end_date, id),
    INDEX idx_volunteer_programs_latest (listed, last_posted_at, id),
    INDEX idx_volunteer_programs_organization (organization_id, recruit_end_date),
    INDEX idx_volunteer_programs_status_deadline (status, recruit_end_date),
    INDEX idx_volunteer_programs_alert (alerted_at),
    CONSTRAINT fk_volunteer_programs_organization FOREIGN KEY (organization_id) REFERENCES volunteer_organizations (id),
    CONSTRAINT fk_volunteer_programs_event FOREIGN KEY (event_id) REFERENCES events (id) ON DELETE SET NULL
);

CREATE TABLE volunteer_postings (
    id                    BIGINT        NOT NULL AUTO_INCREMENT,
    program_id            BIGINT        NOT NULL,
    source                VARCHAR(10)   NOT NULL COMMENT 'V1365, VMS',
    source_id             VARCHAR(30)   NOT NULL COMMENT '1365 프로그램 등록번호, VMS 모집글 번호',
    status                VARCHAR(20)   NOT NULL COMMENT 'UPCOMING, OPEN, CLOSED',
    title                 VARCHAR(300)  NOT NULL,
    organization_name     VARCHAR(200)  NOT NULL COMMENT '봉사하는 기관 (1365 모집기관, VMS 봉사활동처)',
    registrant_name       VARCHAR(200)  NULL COMMENT '공고를 올린 곳 (1365 등록기관, VMS 센터)',
    registrant_code       VARCHAR(20)   NULL COMMENT 'VMS 센터 코드',
    series_key            VARCHAR(300)  NOT NULL COMMENT '등록기관 + 회차 표현을 지운 제목. 같은 값이면 한 카드',
    title_key             VARCHAR(300)  NOT NULL COMMENT '회차 표현을 지운 제목. 출처 간 중복을 찾는다',
    service_field         VARCHAR(100)  NULL,
    region                VARCHAR(20)   NULL,
    district_code         VARCHAR(10)   NULL COMMENT '1365 시군구 코드',
    sigungu               VARCHAR(40)   NULL,
    place                 VARCHAR(300)  NULL,
    address               VARCHAR(300)  NULL,
    latitude              DOUBLE        NULL,
    longitude             DOUBLE        NULL,
    recruit_start_date    DATE          NULL,
    recruit_end_date      DATE          NULL,
    activity_start_date   DATE          NULL,
    activity_end_date     DATE          NULL,
    activity_start_time   TIME          NULL,
    activity_end_time     TIME          NULL,
    weekdays              VARCHAR(7)    NULL,
    schedule_text         VARCHAR(200)  NULL COMMENT 'VMS 활동주기 원문',
    recurring             BIT(1)        NULL COMMENT 'VMS 정기/비정기',
    online                BIT(1)        NOT NULL,
    recruit_count         INT           NULL,
    applied_count         INT           NULL,
    adult_allowed         BIT(1)        NULL,
    youth_allowed         BIT(1)        NULL,
    group_allowed         BIT(1)        NULL,
    family_allowed        BIT(1)        NULL,
    min_age               INT           NULL,
    max_age               INT           NULL,
    gender                VARCHAR(20)   NULL,
    target_group          VARCHAR(200)  NULL,
    requirements          VARCHAR(1000) NULL,
    pre_training          VARCHAR(500)  NULL,
    content               TEXT          NULL,
    content_truncated     BIT(1)        NOT NULL DEFAULT b'0' COMMENT '1365 본문은 1000자에서 잘린다',
    content_key           VARCHAR(64)   NULL COMMENT 'AI 요약 키 (volunteer_enrichments.content_key)',
    phone                 VARCHAR(40)   NULL COMMENT '기관 대표 연락처. 담당자 이름·이메일은 두지 않는다',
    source_url            VARCHAR(500)  NOT NULL,
    category              VARCHAR(30)   NOT NULL,
    license_required      BIT(1)        NOT NULL,
    student_only          BIT(1)        NOT NULL,
    youth_only            BIT(1)        NOT NULL,
    nurse_preferred       BIT(1)        NOT NULL,
    student_welcome       BIT(1)        NOT NULL,
    patient_contact       BIT(1)        NOT NULL,
    classification_reason VARCHAR(100)  NULL COMMENT '분류 근거가 된 표현',
    classifier_version    INT           NOT NULL,
    list_hash             VARCHAR(64)   NOT NULL COMMENT '목록 응답 값의 해시. 같으면 쓰지 않는다',
    detail_fetched_at     DATETIME(6)   NULL,
    detail_due_at         DATETIME(6)   NULL COMMENT '상세를 읽을 때. NULL 이면 읽지 않는다',
    detail_failures       INT           NOT NULL DEFAULT 0,
    first_seen_at         DATETIME(6)   NOT NULL,
    closed_at             DATETIME(6)   NULL,
    created_at            DATETIME(6)   NOT NULL,
    updated_at            DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_volunteer_postings_source UNIQUE (source, source_id),
    INDEX idx_volunteer_postings_program (program_id, status),
    INDEX idx_volunteer_postings_series (series_key),
    INDEX idx_volunteer_postings_title (title_key),
    INDEX idx_volunteer_postings_detail_due (source, detail_due_at),
    INDEX idx_volunteer_postings_content (content_key),
    INDEX idx_volunteer_postings_status_deadline (status, recruit_end_date),
    CONSTRAINT fk_volunteer_postings_program FOREIGN KEY (program_id) REFERENCES volunteer_programs (id)
);

CREATE TABLE volunteer_centers (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    center_code VARCHAR(20)  NOT NULL,
    name        VARCHAR(200) NOT NULL,
    type_name   VARCHAR(60)  NULL,
    area_name   VARCHAR(20)  NULL,
    address     VARCHAR(300) NULL,
    phone       VARCHAR(40)  NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_volunteer_centers_code UNIQUE (center_code)
);

CREATE TABLE volunteer_enrichments (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    content_key          VARCHAR(64)  NOT NULL,
    prompt_version       VARCHAR(40)  NOT NULL,
    model                VARCHAR(60)  NULL,
    summary              VARCHAR(300) NOT NULL,
    license_required     BIT(1)       NULL COMMENT 'AI 가 본문 근거로 판단한 자격. NULL 이면 규칙 분류를 쓴다',
    student_only         BIT(1)       NULL,
    nurse_preferred      BIT(1)       NULL,
    student_welcome      BIT(1)       NULL,
    patient_contact      BIT(1)       NULL,
    eligibility_evidence VARCHAR(500) NULL COMMENT '자격 판단의 본문 인용',
    details              TEXT         NOT NULL COMMENT '표시용 목록 JSON: 하는 일, 혜택, 준비, 태그',
    created_at           DATETIME(6)  NOT NULL,
    updated_at           DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_volunteer_enrichments_content UNIQUE (content_key)
);

CREATE TABLE volunteer_bookmarks (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL,
    program_id BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_volunteer_bookmarks_user_program UNIQUE (user_id, program_id),
    INDEX idx_volunteer_bookmarks_program (program_id),
    CONSTRAINT fk_volunteer_bookmarks_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_volunteer_bookmarks_program FOREIGN KEY (program_id) REFERENCES volunteer_programs (id) ON DELETE CASCADE
);

CREATE TABLE volunteer_sync_states (
    task              VARCHAR(30)  NOT NULL,
    last_started_at   DATETIME(6)  NULL,
    last_succeeded_at DATETIME(6)  NULL,
    last_failed_at    DATETIME(6)  NULL,
    last_error        VARCHAR(500) NULL,
    PRIMARY KEY (task)
);

CREATE TABLE scheduler_leases (
    name        VARCHAR(50)  NOT NULL,
    owner       VARCHAR(100) NULL,
    lease_until DATETIME(6)  NULL,
    PRIMARY KEY (name)
);

CREATE TABLE external_api_daily_usages (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    api           VARCHAR(30) NOT NULL,
    usage_date    DATE        NOT NULL COMMENT '공급자 한도가 초기화되는 한국 날짜',
    call_count    INT         NOT NULL,
    blocked_until DATETIME(6) NULL COMMENT '공급자가 한도 초과로 거절해 이때까지 부르지 않는다',
    PRIMARY KEY (id),
    CONSTRAINT uk_external_api_daily_usages UNIQUE (api, usage_date)
);

ALTER TABLE alarms
    ADD COLUMN volunteer_program_id BIGINT NULL COMMENT '봉사 카드 알림의 대상',
    ADD CONSTRAINT uk_alarms_user_volunteer_type UNIQUE (user_id, volunteer_program_id, type),
    ADD CONSTRAINT fk_alarm_volunteer_program FOREIGN KEY (volunteer_program_id) REFERENCES volunteer_programs (id) ON DELETE CASCADE;

ALTER TABLE subscriptions
    ADD COLUMN volunteer_organization_id BIGINT      NULL COMMENT 'VOLUNTEER_ORGANIZATION 구독 대상',
    ADD COLUMN region                    VARCHAR(20) NULL COMMENT 'VOLUNTEER_REGION 구독 지역',
    ADD COLUMN sigungu                   VARCHAR(40) NULL,
    ADD COLUMN eligibility               VARCHAR(20) NULL COMMENT '봉사 구독의 자격 조건 (ALL, NURSING_STUDENT, NURSE)',
    ADD CONSTRAINT fk_subscription_volunteer_organization FOREIGN KEY (volunteer_organization_id) REFERENCES volunteer_organizations (id) ON DELETE CASCADE;
