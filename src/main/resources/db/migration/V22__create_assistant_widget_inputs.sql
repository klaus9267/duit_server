-- AI 비서 위젯 입력 (domain.assistant, rules/assistant.md "위젯 입력")
--
-- assistant_widget_inputs      사용자가 답 위젯(퀴즈·계산기·선택지·체크리스트·입력칸)에 넣은 값. 위젯 하나에 한 행이고, 고칠 때마다 통째로 바꾼다.
--                              revision 은 고칠 때마다 1씩 늘어 기기들이 더 새 값만 받아들이게 한다.
--                              reported_revision 은 비서에게 알린 revision: 다음 질문에는 그 뒤로 바뀐 위젯만 [위젯 입력]으로 붙인다.
-- assistant_turns.widget_note  질문할 때 붙인 [위젯 입력] 글. 지난 차례를 프롬프트에 다시 넣을 때 똑같이 써서 공급자 캐시가 맞는다.
--
-- 회원 탈퇴 시 DB 외래키(ON DELETE CASCADE)로 함께 지운다.
-- 새 테이블과 NULL 열 하나만 더하므로 blue-green 전환 중 이전 버전 서버는 영향이 없다.
CREATE TABLE assistant_widget_inputs (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    user_id           BIGINT      NOT NULL,
    turn_id           BIGINT      NOT NULL,
    widget_id         VARCHAR(40) NOT NULL,
    inputs_json       TEXT        NOT NULL COMMENT '{"state":{이름:값}, "quizzes":{노드 경로:{"answers":{문제 id:고른 값}, "index", "finished"}}}',
    revision          INT         NOT NULL DEFAULT 1 COMMENT '고칠 때마다 1씩 는다',
    reported_revision INT         NOT NULL DEFAULT 0 COMMENT '비서에게 알린 revision',
    created_at        DATETIME(6) NOT NULL,
    updated_at        DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_assistant_widget_inputs_turn_widget UNIQUE (turn_id, widget_id),
    INDEX idx_assistant_widget_inputs_user_updated (user_id, updated_at),
    CONSTRAINT fk_assistant_widget_inputs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_assistant_widget_inputs_turn FOREIGN KEY (turn_id) REFERENCES assistant_turns (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE assistant_turns
    ADD COLUMN widget_note TEXT NULL COMMENT '질문 앞에 붙인 [위젯 입력] (지난 차례를 다시 만들 때 똑같이 쓴다)';
