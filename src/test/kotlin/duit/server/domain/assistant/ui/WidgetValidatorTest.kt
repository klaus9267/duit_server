package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.TextNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("위젯 검증기")
class WidgetValidatorTest {

    private val objectMapper = jacksonObjectMapper()
    private val validator = WidgetValidator(objectMapper)

    private val known: Map<EntityRef, ObjectNode> = mapOf(
        "event:1" to """{"title": "2026 간호 학술대회", "imageUrl": "https://cdn.dutyit.net/events/1.png", "isBookmarked": false}""",
        "event:2" to """{"title": "보수교육 설명회"}""",
        "job:10" to """{"title": "서울대병원 신규 간호사 채용", "deadline": "2026-12-31"}""",
        "job:11" to """{"title": "세브란스 경력 간호사 채용"}""",
        "company:5" to """{"name": "서울대학교병원"}""",
        "volunteer:7" to """{"title": "지역 보건소 건강검진 봉사"}""",
    ).entries.associate { (key, json) -> EntityRef.parse(key)!! to objectMapper.readTree(json) as ObjectNode }

    private class FakeHydrator(private val known: Map<EntityRef, ObjectNode>) : WidgetEntityHydrator {
        val calls = mutableListOf<Set<EntityRef>>()

        override fun hydrate(refs: Set<EntityRef>): Map<EntityRef, ObjectNode> {
            calls += refs
            return known.filterKeys { it in refs }
        }
    }

    private class FakeMinter(private val refuse: (ServerActionSpec) -> String? = { null }) : WidgetActionMinter {
        val minted = mutableListOf<ServerActionSpec>()

        override fun mint(action: ServerActionSpec): String {
            refuse(action)?.let { throw IllegalArgumentException(it) }
            minted += action
            return "act_${minted.size}"
        }
    }

    private var hydrator = FakeHydrator(known)
    private var minter = FakeMinter()

    private fun validate(json: String): WidgetValidationResult = validate(objectMapper.readTree(json))

    private fun validate(spec: JsonNode): WidgetValidationResult = validator.validate(spec, hydrator, minter)

    private fun valid(json: String): WidgetValidationResult.Valid = when (val result = validate(json)) {
        is WidgetValidationResult.Valid -> result
        is WidgetValidationResult.Invalid -> throw AssertionError("유효해야 하는데 오류: ${result.errors}")
    }

    private fun invalid(json: String): WidgetValidationResult.Invalid = when (val result = validate(json)) {
        is WidgetValidationResult.Invalid -> result
        is WidgetValidationResult.Valid -> throw AssertionError("오류가 나야 하는데 통과: ${result.widget}")
    }

    private fun WidgetValidationResult.Invalid.assertError(path: String, vararg fragments: String) {
        val messages = errors.filter { it.path == path }.map { it.message }
        assertTrue(messages.any { message -> fragments.all { it in message } }) { "$path 에 ${fragments.toList()} 오류가 없어요: $errors" }
    }

    private fun WidgetValidationResult.hasWarning(path: String, fragment: String = ""): Boolean =
        warnings.any { it.path == path && fragment in it.message }

    @Nested
    @DisplayName("정상 위젯")
    inner class ValidWidgets {

        @Test
        fun `O·X 퀴즈 — 빠진 id 를 붙이고 보기 줄임 표기를 풀고 wrong 이름을 허용한다`() {
            val result = valid(
                """
                {
                  "title": "수액 계산 O/X 퀴즈",
                  "root": {
                    "type": "quiz",
                    "title": "O/X 퀴즈",
                    "questions": [
                      {"prompt": "수액 1L 를 8시간에 주면 시간당 125mL 다", "choices": [{"label": "O", "value": "O"}, {"label": "X", "value": "X"}], "answer": "O", "explanation": "1000 ÷ 8 = 125"},
                      {"id": "q9", "question": "gtt 는 방울 수를 뜻한다", "options": ["O", "X"], "correct": "O"}
                    ],
                    "reviewPrompt": "틀린 문제({{wrong}})의 개념을 집중적으로 설명해 줘",
                    "passRatio": 0.8
                  }
                }
                """,
            )
            val root = result.widget.get("root")
            assertEquals("quiz", root.get("type").asText())
            assertEquals("q1", root.at("/questions/0/id").asText())
            assertEquals("q9", root.at("/questions/1/id").asText())
            assertEquals("gtt 는 방울 수를 뜻한다", root.at("/questions/1/prompt").asText())
            assertEquals("X", root.at("/questions/1/choices/1/value").asText())
            assertEquals("O", root.at("/questions/1/answer").asText())
            assertEquals("틀린 문제({{wrong}})의 개념을 집중적으로 설명해 줘", root.get("reviewPrompt").asText())
            assertEquals(0.8, root.get("passRatio").asDouble())
            assertTrue(result.hasWarning("root.questions", "q1"))
            assertTrue(result.hasWarning("root.questions[1]", "'question' → 'prompt'"))
            assertEquals("수액 계산 O/X 퀴즈\nO/X 퀴즈\nQ1. 수액 1L 를 8시간에 주면 시간당 125mL 다\nQ2. gtt 는 방울 수를 뜻한다", result.fallbackText)
        }

        @Test
        fun `희석 계산기 — 슬라이더·computed·SVG 식이 함께 검사되고 대체 글은 처음 값으로 계산된다`() {
            val beaker = "<svg viewBox=\\\"0 0 120 160\\\"><rect x=\\\"10\\\" y=\\\"10\\\" width=\\\"100\\\" height=\\\"140\\\" fill=\\\"none\\\" stroke=\\\"@muted\\\"/>" +
                "<rect x=\\\"12\\\" y=\\\"{{148 - level * 1.36}}\\\" width=\\\"96\\\" height=\\\"{{level * 1.36}}\\\" fill=\\\"@primary\\\"/></svg>"
            val result = valid(
                """
                {
                  "title": "희석 계산기",
                  "state": {"stock": 100, "target": 20, "volume": 500},
                  "computed": {
                    "needed": "round(target * volume / stock, 1)",
                    "diluent": "{{volume}} - needed",
                    "level": "clamp(needed / volume * 100, 0, 100)"
                  },
                  "root": {"type": "column", "children": [
                    {"type": "slider", "bind": "target", "min": 1, "max": 100, "step": 1, "label": "목표 농도", "unit": "%"},
                    {"type": "stat_grid", "items": [{"label": "원액", "value": "{{needed}} mL"}, {"label": "희석액", "value": "{{diluent}} mL"}]},
                    {"type": "svg", "alt": "비커 그림", "height": 160, "svg": "$beaker"},
                    {"type": "text", "value": "원액 {{needed}} mL 에 희석액 {{diluent}} mL 를 섞으세요"}
                  ]}
                }
                """,
            )
            val widget = result.widget
            assertEquals("volume - needed", widget.at("/computed/diluent").asText())
            assertEquals("round(target * volume / stock, 1)", widget.at("/computed/needed").asText())
            val svg = widget.at("/root/children/2/svg").asText()
            assertTrue(svg.contains("y=\"{{148 - level * 1.36}}\"")) { svg }
            assertTrue(svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\""))
            assertEquals(
                "희석 계산기\n원액: 100 mL\n희석액: 400 mL\n비커 그림\n원액 100 mL 에 희석액 400 mL 를 섞으세요",
                result.fallbackText,
            )
            assertTrue(result.entityRefs.isEmpty())
            assertTrue(hydrator.calls.isEmpty())
        }

        @Test
        fun `비교 표 — _target 참조를 모아 한 번에 채운다`() {
            val result = valid(
                """
                {"root": {"type": "table",
                  "columns": [{"key": "name", "label": "병원"}, {"key": "pay", "label": "연봉"}],
                  "rows": [{"name": "서울대병원", "pay": "4,200만원", "_target": "job:10"}, {"name": "세브란스", "pay": 3900, "_target": "job/11", "memo": "x"}],
                  "caption": "2026년 신규 간호사 연봉 비교",
                  "highlightRow": 0}}
                """,
            )
            val root = result.widget.get("root")
            assertEquals("job:10", root.at("/rows/0/_target").asText())
            assertEquals("job:11", root.at("/rows/1/_target").asText())
            assertEquals(3900, root.at("/rows/1/pay").asInt())
            assertFalse(root.get("rows").get(1).has("memo"))
            assertEquals(setOf("job:10", "job:11"), result.widget.get("entities").fieldNames().asSequence().toSet())
            assertEquals(listOf(setOf(EntityRef(EntityKind.JOB, 10), EntityRef(EntityKind.JOB, 11))), hydrator.calls)
            assertTrue(result.hasWarning("root.rows[1]._target", "job:11"))
        }

        @Test
        fun `항목 목록 — 참조만 받아 서버 값으로 채우고 대체 글에 실제 제목을 쓴다`() {
            val result = valid(
                """{"root": {"type": "entity_list", "title": "추천 목록", "items": ["event:1", "job:10", {"ref": "company:5", "note": "집에서 가까워요"}, {"entity": {"kind": "volunteer", "id": 7}}]}}""",
            )
            val entities = result.widget.get("entities")
            assertEquals(listOf("event:1", "job:10", "company:5", "volunteer:7"), entities.fieldNames().asSequence().toList())
            assertEquals("2026 간호 학술대회", entities.at("/event:1/title").asText())
            assertEquals("집에서 가까워요", result.widget.at("/root/items/2/note").asText())
            assertEquals(1, hydrator.calls.size)
            assertEquals(4, result.entityRefs.size)
            assertEquals("추천 목록\n2026 간호 학술대회\n서울대병원 신규 간호사 채용\n서울대학교병원\n지역 보건소 건강검진 봉사", result.fallbackText)
        }

        @Test
        fun `차트 — 글자로 준 숫자를 바꾸고 빈 칸은 null 로 둔다`() {
            val result = valid(
                """{"root": {"type": "bar_chart", "labels": ["10월", "11월", "12월"], "series": [{"name": "공고 수", "values": [12, "15", null]}], "unit": "건", "caption": "월별 공고"}}""",
            )
            val root = result.widget.get("root")
            assertEquals("chart", root.get("type").asText())
            assertEquals("bar", root.get("kind").asText())
            assertEquals("[12,15,null]", root.at("/series/0/values").toString())
            assertTrue(result.hasWarning("root.type"))
            assertTrue(result.hasWarning("root.series[0].values"))
        }

        @Test
        fun `버튼 — 열기는 클라이언트 동작, 북마크는 서버 동작 ID 로 바꾼다`() {
            val result = valid(
                """
                {"state": {"count": 1}, "root": {"type": "row", "children": [
                  {"type": "button", "label": "행사 상세 페이지 열기", "action": {"type": "open", "target": "event:1"}},
                  {"type": "button", "label": "북마크 {{count}}", "action": {"type": "bookmark", "target": "event:1"}},
                  {"type": "button", "label": "북마크 해제", "style": "danger", "action": {"type": "unbookmark", "target": "event:1"}}
                ]}}
                """,
            )
            val children = result.widget.at("/root/children")
            assertEquals("""[{"type":"open","target":"event:1"}]""", children.get(0).get("action").toString())
            assertEquals(
                """[{"type":"server","actionId":"act_1","kind":"bookmark","target":"event:1","destructive":false}]""",
                children.get(1).get("action").toString(),
            )
            assertEquals(
                """[{"type":"server","actionId":"act_2","kind":"unbookmark","target":"event:1","destructive":true}]""",
                children.get(2).get("action").toString(),
            )
            assertEquals(
                listOf(
                    ServerActionSpec(ServerActionType.BOOKMARK_ADD, EntityRef(EntityKind.EVENT, 1), emptyMap(), "북마크"),
                    ServerActionSpec(ServerActionType.BOOKMARK_REMOVE, EntityRef(EntityKind.EVENT, 1), emptyMap(), "북마크 해제"),
                ),
                minter.minted,
            )
            assertTrue(result.hasWarning("root.children[2].action.type", "unbookmark"))
            assertEquals(listOf(setOf(EntityRef(EntityKind.EVENT, 1))), hydrator.calls)
        }

        @Test
        fun `알림 구독 버튼 — 구독 조건을 정리해 동작 ID 를 만든다`() {
            val result = valid(
                """{"root": {"type": "button", "label": "신규 간호사 공고 알림 받기", "action": {"type": "subscribe", "subscription": {"type": "JOB", "keyword": "신규 간호사", "companyId": "5"}}}}""",
            )
            assertEquals("subscribe", result.widget.at("/root/action/0/kind").asText())
            assertEquals(
                ServerActionSpec(ServerActionType.SUBSCRIBE, null, mapOf("type" to "JOB", "keyword" to "신규 간호사", "companyId" to 5L), "신규 간호사 공고 알림 받기"),
                minter.minted.single(),
            )
        }

        @Test
        fun `set·reset — {{ }} 로 감싼 값은 expr 로 바꾸고 없는 state 는 만든다`() {
            val result = valid(
                """
                {"state": {"score": 0}, "root": {"type": "column", "children": [
                  {"type": "button", "label": "+1", "action": {"type": "set", "key": "score", "value": "{{score + 1}}"}},
                  {"type": "button", "label": "처음부터", "action": [{"type": "set", "key": "picked", "value": []}, {"type": "retry"}]}
                ]}}
                """,
            )
            val widget = result.widget
            assertEquals("""[{"type":"set","key":"score","expr":"score + 1"}]""", widget.at("/root/children/0/action").toString())
            assertEquals("""[{"type":"set","key":"picked","value":[]},{"type":"reset"}]""", widget.at("/root/children/1/action").toString())
            assertEquals("""{"score":0,"picked":[]}""", widget.get("state").toString())
            assertTrue(result.hasWarning("root.children[0].action.value"))
            assertTrue(result.hasWarning("root.children[1].action[0].key", "picked"))
        }

        @Test
        fun `입력 노드는 bind 한 state 의 처음 값을 알맞게 만든다`() {
            val result = valid(
                """
                {"root": {"type": "column", "children": [
                  {"type": "choice", "bind": "answer", "options": ["A", "B"], "label": "고르세요"},
                  {"type": "choice", "bind": "picked", "multiple": true, "options": [{"label": "가", "value": 1}, {"label": "나", "value": 2}]},
                  {"type": "toggle", "bind": "agree", "label": "동의"},
                  {"type": "slider", "bind": "dose", "min": 5, "max": 50},
                  {"type": "text_input", "bind": "memo", "label": "메모"},
                  {"type": "checklist", "bind": "done", "items": ["손 씻기", "환자 확인"]}
                ]}}
                """,
            )
            assertEquals("""{"answer":null,"picked":[],"agree":false,"dose":5,"memo":"","done":[]}""", result.widget.get("state").toString())
            assertEquals("""[{"label":"A","value":"A"},{"label":"B","value":"B"}]""", result.widget.at("/root/children/0/options").toString())
            assertEquals("c2", result.widget.at("/root/children/5/items/1/id").asText())
        }

        @Test
        fun `자주 틀리는 이름·값은 고치고 경고한다`() {
            val result = valid(
                """
                {"state": {"score": 3}, "root": {"type": "vstack", "spacing": "large", "children": [
                  {"type": "heading", "text": "결과"},
                  {"type": "text", "value": "합격", "visible": "state.score >= {{3}}", "color": "green"},
                  {"type": "progress", "value": 75},
                  {"type": "button", "label": "북마크 보기", "onPress": {"type": "navigate", "screen": "bookmark"}},
                  {"type": "job_card", "ref": 10},
                  {"type": "countdown", "to": "2026.12.25", "label": "마감까지"}
                ]}}
                """,
            )
            val root = result.widget.get("root")
            assertTrue(root.toString().startsWith("""{"type":"column","children":[""")) { root.toString() }
            assertEquals("lg", root.get("gap").asText())
            assertEquals("""{"type":"text","value":"결과","style":"title"}""", root.at("/children/0").toString())
            assertEquals("score >= 3", root.at("/children/1/visible").asText())
            assertEquals("success", root.at("/children/1/tone").asText())
            assertEquals(0.75, root.at("/children/2/value").asDouble())
            assertEquals("""[{"type":"open","page":"bookmarks"}]""", root.at("/children/3/action").toString())
            assertEquals("job:10", root.at("/children/4/ref").asText())
            assertEquals("2026-12-25", root.at("/children/5/to").asText())
            assertTrue(result.hasWarning("root.children[1].visible", "state.이름"))
            assertTrue(result.hasWarning("root.children[2].value", "0.75"))
            assertTrue(result.hasWarning("root.children[4].ref", "job:10"))
        }

        @Test
        fun `날짜는 서울 시간 분 단위로 맞춘다`() {
            val result = valid(
                """{"root": {"type": "timeline", "items": [
                    {"date": "2026-12-25T09:00:00Z", "title": "접수 마감"},
                    {"date": "2026-12-26 10:30", "title": "면접"},
                    {"date": "2026-12-27", "title": "발표", "target": "job:10"}]}}""",
            )
            val items = result.widget.at("/root/items")
            assertEquals("2026-12-25T18:00", items.at("/0/date").asText())
            assertEquals("2026-12-26T10:30", items.at("/1/date").asText())
            assertEquals("2026-12-27", items.at("/2/date").asText())
            assertTrue(result.fallbackText.contains("2026-12-25T18:00 접수 마감"))
        }

        @Test
        fun `행사 사진이 없으면 image 노드를 빼고, 최상위면 행사 카드로 바꾼다`() {
            val nested = valid(
                """{"root": {"type": "column", "children": [{"type": "image", "ref": "event:1"}, {"type": "image", "ref": "event:2"}, {"type": "text", "value": "x"}]}}""",
            )
            assertEquals(
                listOf("image", "text"),
                nested.widget.at("/root/children").map { it.get("type").asText() },
            )
            assertTrue(nested.hasWarning("root.children[1]", "event:2"))

            val top = valid("""{"root": {"type": "image", "ref": "event:2"}}""")
            assertEquals("""{"type":"event_card","ref":"event:2"}""", top.widget.get("root").toString())
        }

        @Test
        fun `겉모양이 달라도 받아 준다 — 노드 하나, children 묶음, JSON 글자`() {
            assertEquals("text", valid("""{"type": "text", "value": "안녕하세요", "state": {"n": 1}}""").widget.at("/root/type").asText())

            val children = valid("""{"title": "안내", "children": [{"type": "text", "value": "a"}, "b"]}""")
            assertEquals("""{"type":"column","children":[{"type":"text","value":"a"},{"type":"text","value":"b"}]}""", children.widget.get("root").toString())
            assertTrue(children.hasWarning("root.children[1]"))

            val text = validate(TextNode.valueOf("""{"root": {"type": "text", "value": "a"}}"""))
            assertTrue(text is WidgetValidationResult.Valid)
            assertTrue(text.hasWarning("widget"))
        }

        @Test
        fun `정규형 — 버전·ID·state·computed·root·entities 를 담는다`() {
            val result = valid("""{"title": "${"가".repeat(100)}", "root": {"type": "event_card", "entity": "event:1", "variant": "small"}, "v": 3, "id": "x", "extra": 1}""")
            val widget = result.widget
            assertEquals(listOf("v", "id", "title", "state", "computed", "root", "entities"), widget.fieldNames().asSequence().toList())
            assertEquals(1, widget.get("v").asInt())
            assertTrue(Regex("^w_[a-z0-9]{12}$").matches(widget.get("id").asText()))
            assertEquals(WidgetValidator.MAX_TITLE, widget.get("title").asText().length)
            assertEquals("""{"type":"event_card","ref":"event:1","variant":"compact"}""", widget.get("root").toString())
            assertEquals("2026 간호 학술대회", widget.at("/entities/event:1/title").asText())
            assertTrue(result.hasWarning("title"))
            assertTrue(result.hasWarning("widget", "'extra'"))
            assertFalse(result.warnings.any { "'v'" in it.message || "'id'" in it.message })
        }

        @Test
        fun `markdown 은 듀잇 링크만 허용한다`() {
            valid("""{"root": {"type": "markdown", "value": "**공지** [듀잇에서 보기](https://www.dutyit.net/events/1) · a < b > c"}}""")
        }

        @Test
        fun `대체 글은 1000자에서 자른다`() {
            val texts = (1..30).joinToString(", ") { """{"type": "text", "value": "${"문장$it ".repeat(10)}"}""" }
            val result = valid("""{"root": {"type": "column", "children": [$texts]}}""")
            assertEquals(WidgetValidator.MAX_FALLBACK, result.fallbackText.length)
            assertTrue(result.fallbackText.endsWith("…"))
        }
    }

    @Nested
    @DisplayName("오류")
    inner class Errors {

        @Test
        fun `모르는 type 은 비슷한 type 을 알려 준다`() {
            invalid("""{"root": {"type": "buton", "label": "x"}}""").assertError("root.type", "'buton'", "'button'")
        }

        @Test
        fun `필수 속성이 없으면 경로와 함께 알려 준다`() {
            val result = invalid("""{"root": {"type": "column", "children": [{"type": "callout", "text": "주의"}, {"type": "button", "label": "x"}]}}""")
            result.assertError("root.children[0].tone", "'tone'")
            result.assertError("root.children[1].action", "'action'")
        }

        @Test
        fun `없는 enum 값은 쓸 수 있는 값을 알려 준다`() {
            invalid("""{"root": {"type": "text", "value": "x", "style": "giant"}}""").assertError("root.style", "'giant'", "caption")
        }

        @Test
        fun `모르는 이름은 비슷한 이름을 알려 준다`() {
            val result = invalid("""{"state": {"score": 0}, "root": {"type": "text", "value": "점수 {{socre}}", "visible": "round > 1"}}""")
            result.assertError("root.value", "'socre'", "'score'")
            result.assertError("root.visible", "'round'", "round(...)")
        }

        @Test
        fun `식 문법 오류를 알려 준다`() {
            invalid("""{"state": {"a": 1}, "root": {"type": "text", "value": "{{a +}}"}}""").assertError("root.value", "식 오류")
        }

        @Test
        fun `computed 순환을 찾는다`() {
            invalid("""{"computed": {"a": "b + 1", "b": "a + 1"}, "root": {"type": "text", "value": "{{a}}"}}""")
                .assertError("computed.a", "a → b → a")
        }

        @Test
        fun `state·computed 이름 규칙`() {
            val result = invalid("""{"state": {"1x": 0, "state": 1, "ok": 2}, "computed": {"ok": "1"}, "root": {"type": "text", "value": "x"}}""")
            result.assertError("state.1x", "1x")
            result.assertError("state.state", "'state'")
            result.assertError("computed.ok", "state 에도")
        }

        @Test
        fun `잘못된 항목 참조·종류가 다른 참조·없는 항목`() {
            invalid("""{"root": {"type": "job_card", "ref": "hospital-12"}}""").assertError("root.ref", "job:123")
            invalid("""{"root": {"type": "job_card", "ref": "event:1"}}""").assertError("root.ref", "event_card")
            invalid("""{"root": {"type": "image", "ref": "job:10"}}""").assertError("root.ref", "event:id")

            val missing = invalid("""{"root": {"type": "column", "children": [{"type": "job_card", "ref": "job:999"}, {"type": "button", "label": "열기", "action": {"type": "open", "target": "job:999"}}]}}""")
            missing.assertError("root.children[0].ref", "없는 항목 job:999")
            missing.assertError("root.children[1].action.target", "없는 항목 job:999")
            assertEquals(1, hydrator.calls.size)
        }

        @Test
        fun `markdown 외부 링크·이미지·HTML 은 오류다`() {
            invalid("""{"root": {"type": "markdown", "value": "[신청](https://evil.example/apply)"}}""").assertError("root.value", "dutyit.net")
            invalid("""{"root": {"type": "markdown", "value": "자세히: www.evil.example/a"}}""").assertError("root.value", "dutyit.net")
            invalid("""{"root": {"type": "markdown", "value": "![포스터](https://www.dutyit.net/a.png)"}}""").assertError("root.value", "이미지")
            invalid("""{"root": {"type": "markdown", "value": "<b>굵게</b>"}}""").assertError("root.value", "HTML")
        }

        @Test
        fun `SVG 의 위험한 내용은 오류다`() {
            fun svg(body: String) = """{"root": {"type": "svg", "alt": "그림", "svg": "<svg viewBox=\"0 0 10 10\">$body</svg>"}}"""
            invalid(svg("<script>alert(1)</script>")).assertError("root.svg", "<script>")
            invalid(svg("<foreignObject/>")).assertError("root.svg", "foreignObject")
            invalid(svg("<use href=\\\"javascript:alert(1)\\\"/>")).assertError("root.svg", "javascript:")
            invalid(svg("<rect fill=\\\"url(https://evil.example/x)\\\"/>")).assertError("root.svg", "url(")
            invalid(svg("<text>{{missing}}</text>")).assertError("root.svg", "'missing'")
        }

        @Test
        fun `표·차트·입력의 앞뒤가 맞지 않으면 오류다`() {
            invalid("""{"root": {"type": "table", "columns": [{"key": "_target", "label": "x"}, {"key": "a", "label": "a"}, {"key": "a", "label": "b"}], "rows": [{"a": 1}], "highlightRow": 3}}""").run {
                assertError("root.columns[0].key", "_target")
                assertError("root.columns[2].key", "겹쳐요")
                assertError("root.highlightRow", "0~0")
            }
            invalid("""{"root": {"type": "chart", "kind": "line", "labels": ["a", "b", "c"], "series": [{"name": "s", "values": [1, 2]}]}}""")
                .assertError("root.series[0].values", "labels")
            invalid("""{"root": {"type": "pie", "labels": ["a", "b"], "series": [{"name": "s", "values": [3, -1]}]}}""")
                .assertError("root.series[0].values[1]", "음수")
            invalid("""{"root": {"type": "slider", "bind": "x", "min": 10, "max": 5, "step": 0}}""").run {
                assertError("root.max", "min")
                assertError("root.step", "0보다")
            }
            invalid("""{"root": {"type": "choice", "bind": "x", "options": [{"label": "A", "value": 1}, {"label": "B", "value": 1.0}]}}""")
                .assertError("root.options[1].value", "겹쳐요")
            invalid("""{"root": {"type": "accordion", "items": [{"title": "a", "children": [{"type": "text", "value": "x"}]}], "expanded": 1}}""")
                .assertError("root.expanded", "0~0")
            invalid("""{"root": {"type": "progress", "value": 150}}""").assertError("root.value", "0~1")
        }

        @Test
        fun `퀴즈 정답은 보기의 value 여야 하고, 보기 글로 쓰면 고쳐 준다`() {
            val fixed = valid(
                """{"root": {"type": "quiz", "questions": [{"id": "a", "prompt": "p", "choices": [{"label": "맞다", "value": "O"}, {"label": "아니다", "value": "X"}], "answer": "맞다"}]}}""",
            )
            assertEquals("O", fixed.widget.at("/root/questions/0/answer").asText())
            assertTrue(fixed.hasWarning("root.questions[0].answer"))

            invalid("""{"root": {"type": "quiz", "questions": [{"id": "a", "prompt": "p", "choices": ["O", "X"], "answer": "Y"}, {"id": "a", "prompt": "q", "choices": ["O", "O"], "answer": "O"}]}}""").run {
                assertError("root.questions[0].answer", "choices")
                assertError("root.questions[1].id", "겹쳐요")
                assertError("root.questions[1].choices[1].value", "겹쳐요")
            }
        }

        @Test
        fun `동작 규칙 — open 은 target·page 중 하나, set 은 computed 에 못 쓴다`() {
            invalid("""{"root": {"type": "button", "label": "x", "action": {"type": "open", "target": "event:1", "page": "home"}}}""").assertError("root.action", "하나만")
            invalid("""{"root": {"type": "button", "label": "x", "action": {"type": "open"}}}""").assertError("root.action", "하나만")
            invalid("""{"computed": {"total": "1 + 1"}, "root": {"type": "button", "label": "x", "action": {"type": "set", "key": "total", "value": 3}}}""")
                .assertError("root.action.key", "computed")
            invalid("""{"root": {"type": "button", "label": "x", "action": {"type": "teleport"}}}""").assertError("root.action.type", "'teleport'")
            invalid("""{"root": {"type": "button", "label": "x", "action": [{"type": "reset"}, {"type": "reset"}, {"type": "reset"}, {"type": "reset"}]}}""")
                .assertError("root.action", "1~3개")
        }

        @Test
        fun `겉모양이 틀리면 widget 경로로 알려 준다`() {
            assertEquals("widget", (validate("[1, 2]") as WidgetValidationResult.Invalid).errors.single().path)
            invalid("""{"title": "제목만"}""").assertError("widget", "root")
            invalid("""{"root": {"children": []}}""").assertError("root.type", "type")
            assertEquals("widget", (validate(TextNode.valueOf("{not json")) as WidgetValidationResult.Invalid).errors.single().path)
        }
    }

    @Nested
    @DisplayName("한도")
    inner class Limits {

        @Test
        fun `노드는 400개까지`() {
            val column = """{"type": "column", "children": [${List(50) { """{"type": "divider"}""" }.joinToString()}]}"""
            val result = invalid("""{"root": {"type": "column", "children": [${List(8) { column }.joinToString()}]}}""")
            assertEquals(1, result.errors.count { "노드가 너무 많아요" in it.message })
        }

        @Test
        fun `중첩은 14단계까지`() {
            fun nest(depth: Int): String = if (depth == 1) """{"type": "text", "value": "x"}""" else """{"type": "column", "children": [${nest(depth - 1)}]}"""
            valid("""{"root": ${nest(WidgetValidator.MAX_DEPTH)}}""")
            invalid("""{"root": ${nest(WidgetValidator.MAX_DEPTH + 1)}}""").assertError("root" + ".children[0]".repeat(WidgetValidator.MAX_DEPTH), "깊게")
        }

        @Test
        fun `입력은 64KB 까지`() {
            invalid("""{"root": {"type": "markdown", "value": "${"가".repeat(23_000)}"}}""").assertError("widget", "KB")
        }

        @Test
        fun `항목 참조는 40개까지이고 넘으면 조회하지 않는다`() {
            val lists = (0 until 3).joinToString { list -> """{"type": "entity_list", "items": [${(1..15).joinToString { "\"job:${list * 15 + it}\"" }}]}""" }
            invalid("""{"root": {"type": "column", "children": [$lists]}}""").assertError("widget", "45개")
            assertTrue(hydrator.calls.isEmpty())
        }

        @Test
        fun `state 는 50개·4KB 까지`() {
            val many = (1..51).joinToString { "\"s$it\": 0" }
            invalid("""{"state": {$many}, "root": {"type": "text", "value": "x"}}""").assertError("state", "50개")
            invalid("""{"state": {"big": "${"a".repeat(5000)}"}, "root": {"type": "text", "value": "x"}}""").assertError("state", "바이트")
        }

        @Test
        fun `오류는 30개까지만 돌려준다`() {
            val names = (1..40).joinToString("") { "{{n$it}}" }
            val result = invalid("""{"root": {"type": "text", "value": "$names"}}""")
            assertEquals(WidgetValidator.MAX_ERRORS, result.errors.size)
        }
    }

    @Nested
    @DisplayName("서버 동작")
    inner class ServerActions {

        private val bookmarkButton = """{"type": "button", "label": "북마크", "action": {"type": "bookmark", "target": "event:1"}}"""

        @Test
        fun `위젯에 오류가 있으면 동작 ID 를 만들지 않는다`() {
            invalid("""{"root": {"type": "column", "children": [$bookmarkButton, {"type": "buton"}]}}""")
            assertTrue(minter.minted.isEmpty())
        }

        @Test
        fun `없는 항목을 가리키면 동작 ID 를 만들지 않는다`() {
            invalid("""{"root": {"type": "button", "label": "북마크", "action": {"type": "bookmark", "target": "event:404"}}}""")
            assertTrue(minter.minted.isEmpty())
        }

        @Test
        fun `동작을 만들 수 없으면 그 경로의 오류가 된다`() {
            minter = FakeMinter { if (it.type == ServerActionType.UNSUBSCRIBE) "남의 구독이에요" else null }
            val result = invalid(
                """{"root": {"type": "column", "children": [$bookmarkButton, {"type": "button", "label": "알림 끄기", "action": [{"type": "unsubscribe", "id": 77}]}]}}""",
            )
            result.assertError("root.children[1].action[0]", "남의 구독이에요")
            assertEquals(listOf(ServerActionType.BOOKMARK_ADD), minter.minted.map { it.type })
        }

        @Test
        fun `라벨이 없으면 기본 문구를 쓴다`() {
            valid("""{"root": {"type": "list", "items": [{"title": "{{name}}", "action": {"type": "bookmark", "target": "job:10", "value": false}}]}, "state": {"name": "공고"}}""")
            assertEquals("북마크 해제", minter.minted.single().label)
            assertNull(minter.minted.single().params["subscriptionId"])
        }
    }
}
