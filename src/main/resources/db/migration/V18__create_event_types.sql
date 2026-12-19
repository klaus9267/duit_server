-- 행사 유형을 코드의 enum 에서 테이블로 옮긴다. 관리자와 운영 도구(API 키)가 유형을 추가·수정·삭제한다.
--
-- event_types: 유형 한 개당 한 행. 앱·웹·서퍼는 GET /api/v1/event-types 로 이름(name)·설명(description)을 받는다.
--   code: 행사·구독이 가리키는 키 (만든 뒤 바꾸지 않는다)
--   legacy_code: 유형 11개가 박혀 있는 옛 앱에서 이 유형 대신 보일 기본 유형. 기본 유형 11개는 자기 자신
-- events.event_type 은 ENUM 이라 새 유형을 넣을 수 없어 VARCHAR 로 바꾸고, 행사·구독이 없는 유형을 가리키지 못하게 외래키를 건다.
-- 운영 데이터 확인(2026-12-20): events.event_type 은 NULL 이 없고, 두 테이블 모두 아래 11개 코드만 쓴다.
--
-- blue-green 전환 중 함께 도는 이전 서버는 그대로 동작한다: 같은 11개 코드를 VARCHAR 로 읽고 쓰며, 외래키도 통과한다.
-- 새 유형은 이전 서버가 내려간 뒤에 추가한다 (이전 서버의 enum 이 모르는 값을 읽지 않게).
CREATE TABLE event_types (
    code          VARCHAR(30)  NOT NULL,
    name          VARCHAR(30)  NOT NULL,
    description   VARCHAR(300) NOT NULL,
    display_order INT          NOT NULL,
    legacy_code   VARCHAR(30)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (code),
    CONSTRAINT uk_event_types_name UNIQUE (name),
    CONSTRAINT ck_event_types_legacy_code CHECK (legacy_code IN ('CONFERENCE', 'SEMINAR', 'WEBINAR', 'WORKSHOP', 'CONTEST',
                                                                 'CONTINUING_EDUCATION', 'EDUCATION', 'VOLUNTEER', 'TRAINING',
                                                                 'SUPPORTERS', 'ETC'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at)
VALUES ('CONFERENCE', '컨퍼런스/학술대회',
        '학회·협회·대학이 여는 학술대회, 심포지엄, 컨퍼런스, 포럼. 여러 연자의 발표와 학술 교류가 중심이다. 학술대회의 초록·포스터 접수와 우수 발표 시상도 이 유형이다.',
        10, 'CONFERENCE', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('SEMINAR', '세미나',
        '한 주제를 정해 연자의 강연을 듣고 질의응답하는 짧은 대면 행사. 세미나, 집담회, 특강, 설명회 등이다.',
        20, 'SEMINAR', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('WEBINAR', '웨비나',
        '온라인으로만 진행하는 실시간 강연·세미나. 대면과 온라인을 함께 하는 행사는 대면 행사의 유형을 따른다.',
        30, 'WEBINAR', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('WORKSHOP', '워크숍',
        '참가자가 직접 실습하거나 토의하며 함께 결과물을 만드는 소규모 참여형 행사.',
        40, 'WORKSHOP', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('CONTEST', '공모전',
        '작품·논문·아이디어·사례를 공모해 심사하고 시상하는 대회. 학술대회의 초록 접수나 추첨으로 상품을 주는 퀴즈·댓글 이벤트는 공모전이 아니다.',
        50, 'CONTEST', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('CONTINUING_EDUCATION', '보수교육',
        '간호사 면허 신고에 필요한 보수교육 시간(평점)을 인정하는 교육. 공지에 간호사 보수교육 인정이 적혀 있어야 한다. 의사 연수평점처럼 다른 직종의 평점만 주는 교육은 교육 유형이다.',
        60, 'CONTINUING_EDUCATION', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('EDUCATION', '교육',
        '강의나 실습으로 지식과 술기를 배우는 교육과정·강좌. 주사·술기 교육, 자격 취득 과정, 전문교육과정, 연수강좌처럼 간호사 보수교육 인정이 없는 교육이다.',
        70, 'EDUCATION', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('VOLUNTEER', '봉사',
        '의료봉사, 건강 캠페인·행사 지원처럼 자원봉사자를 모집하는 활동.',
        80, 'VOLUNTEER', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('TRAINING', '연수',
        '기관을 방문하거나 머물며 일정 기간 배우는 연수 프로그램. 해외 연수, 기관 방문·교류 프로그램 등이다. 하루이틀 듣는 술기 교육은 교육 유형이다.',
        90, 'TRAINING', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('SUPPORTERS', '서포터즈',
        '기관·기업의 서포터즈, 기자단, 홍보대사 같은 대외활동 참가자 모집.',
        100, 'SUPPORTERS', '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
       ('ETC', '기타',
        '다른 유형에 맞지 않는 행사. 퀴즈·댓글 이벤트, 챌린지, 장학생 모집 등이다.',
        110, 'ETC', '2026-12-20 00:00:00', '2026-12-20 00:00:00');

-- 표를 한 번만 다시 쓰도록 형 변경과 외래키를 한 문장으로 (외래키가 event_type 인덱스도 만든다: 유형 필터·유형별 행사 수)
ALTER TABLE events
    MODIFY COLUMN event_type VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
    ADD CONSTRAINT fk_events_event_type FOREIGN KEY (event_type) REFERENCES event_types (code);

ALTER TABLE subscriptions
    MODIFY COLUMN event_type VARCHAR(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL,
    ADD CONSTRAINT fk_subscriptions_event_type FOREIGN KEY (event_type) REFERENCES event_types (code);
