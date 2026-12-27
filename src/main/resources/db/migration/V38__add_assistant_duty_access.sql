-- 비서가 근무표를 읽어도 되는지와, 근무표를 보고 답한 차례 (domain.assistant, rules/assistant.md "근무 읽기").
--
-- 허락하기 전에는 읽지 않으므로 이미 있는 대화와 차례는 모두 0 이다. 기본값이 있어, blue-green 전환 중 이전 버전 서버가 새 열을 모르고 넣어도 된다.
ALTER TABLE assistant_threads
    ADD COLUMN duty_access BIT(1) NOT NULL DEFAULT b'0' COMMENT '사용자가 근무표를 읽어도 된다고 했다';

ALTER TABLE assistant_turns
    ADD COLUMN reads_duties BIT(1) NOT NULL DEFAULT b'0' COMMENT '근무표를 보고 답했다. 답은 화면에만 남기고 다음 대화와 요약에 쓰지 않는다';
