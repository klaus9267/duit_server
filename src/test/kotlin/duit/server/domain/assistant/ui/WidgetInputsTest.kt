package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("위젯 입력")
class WidgetInputsTest {
    private val mapper = ObjectMapper()

    private fun json(text: String): JsonNode = mapper.readTree(text)

    @Nested
    @DisplayName("받기")
    inner class Normalize {

        @Test
        fun `입력값과 퀴즈 진행을 다듬고 모르는 키는 뺀다`() {
            val out = WidgetInputs.normalize(
                json(
                    """{"state":{"volume":1000,"tags":["a","b"],"memo":null},
                    "quizzes":{"root.0":{"answers":{"q1":"O","q2":3},"index":1,"finished":true,"extra":1}},
                    "tabs":{"root":1}}"""
                ),
                mapper,
            )

            assertEquals(
                """{"state":{"volume":1000,"tags":["a","b"],"memo":null},"quizzes":{"root.0":{"answers":{"q1":"O","q2":3},"index":1,"finished":true}}}""",
                out.toString(),
            )
        }

        @Test
        fun `퀴즈 진행에 빠진 값은 처음 상태로 채운다`() {
            val out = WidgetInputs.normalize(json("""{"quizzes":{"root.1.t0.2":{}}}"""), mapper)

            assertEquals("""{"quizzes":{"root.1.t0.2":{"answers":{},"index":0,"finished":false}}}""", out.toString())
        }

        @Test
        fun `틀린 모양은 이유와 함께 거절한다`() {
            listOf(
                "[]" to "객체",
                """{"state":[]}""" to "객체",
                """{"state":{"a":{"b":1}}}""" to "글·수·참거짓·null",
                """{"state":{"a":[[1]]}}""" to "글·수·참거짓·null",
                """{"state":{"1a":1}}""" to "이름",
                """{"state":{"long":"${"가".repeat(4_001)}"}}""" to "너무 깁니다",
                """{"state":{"many":[${(1..61).joinToString(",")}]}}""" to "60개",
                """{"quizzes":{"body.0":{}}}""" to "경로",
                """{"quizzes":{"root":{"index":-1}}}""" to "index",
                """{"quizzes":{"root":{"index":1.5}}}""" to "index",
                """{"quizzes":{"root":{"finished":"yes"}}}""" to "finished",
                """{"quizzes":{"root":{"answers":{"q1":{"a":1}}}}}""" to "글·수·참거짓·null",
            ).forEach { (raw, reason) ->
                val error = assertThrows<IllegalArgumentException>(raw) { WidgetInputs.normalize(json(raw), mapper) }
                assertTrue(error.message!!.contains(reason), "$raw → ${error.message}")
            }
            assertThrows<IllegalArgumentException> { WidgetInputs.normalize(null, mapper) }
        }
    }

    @Nested
    @DisplayName("비서에게 알리기")
    inner class Describe {

        private val quiz = json(
            """{"v":1,"id":"w_quiz","title":"간호 기초 퀴즈","root":{"type":"quiz","questions":[
              {"id":"q1","prompt":"손 위생은 환자와 접촉하기 전에 한다","choices":[{"label":"O","value":"O"},{"label":"X","value":"X"}],"answer":"O"},
              {"id":"q2","prompt":"정상 성인의 호흡수는?","choices":[{"label":"12~20회","value":1},{"label":"30~40회","value":2}],"answer":1},
              {"id":"q3","prompt":"체온을 재는 곳이 아닌 것은?","choices":[{"label":"고막","value":"ear"},{"label":"손톱","value":"nail"}],"answer":"nail"}
            ]}}"""
        )

        @Test
        fun `퀴즈는 푼 수와 맞힌 수, 틀린 문제의 고른 답과 정답을 쓴다`() {
            val inputs = json("""{"quizzes":{"root":{"answers":{"q1":"X","q2":1},"index":2,"finished":false}}}""")

            val text = WidgetInputs.describe(quiz, inputs, "국시 퀴즈 3문제 내줘", 1_200)!!

            assertEquals(
                """
                - 「간호 기초 퀴즈」 위젯 (질문 "국시 퀴즈 3문제 내줘"의 답)
                  퀴즈: 3문제 중 2문제 풂, 1문제 맞힘 (푸는 중)
                  틀림 1번 「손 위생은 환자와 접촉하기 전에 한다」 고른 답: X, 정답: O
                  맞힘 2번
                """.trimIndent(),
                text,
            )
        }

        @Test
        fun `숫자 값으로 고른 답도 정답과 맞춰 본다`() {
            val inputs = json("""{"quizzes":{"root":{"answers":{"q2":2.0,"q3":"nail"},"index":2,"finished":true}}}""")

            val text = WidgetInputs.describe(quiz, inputs, null, 1_200)!!

            assertTrue(text.contains("3문제 중 2문제 풂, 1문제 맞힘 (다 풂)"), text)
            assertTrue(text.contains("틀림 2번 「정상 성인의 호흡수는?」 고른 답: 30~40회, 정답: 12~20회"), text)
            assertTrue(text.contains("맞힘 3번"), text)
            assertFalse(text.contains("질문"), "질문을 모르면 쓰지 않는다: $text")
        }

        @Test
        fun `탭·카드 속 퀴즈는 앱과 같은 경로로 찾고, 경로가 맞지 않으면 하나뿐인 퀴즈로 본다`() {
            val nested = json(
                """{"v":1,"id":"w_tabs","root":{"type":"column","children":[
                  {"type":"text","value":"오늘의 공부"},
                  {"type":"tabs","tabs":[
                    {"label":"개념","children":[{"type":"markdown","value":"손 위생 5가지 시점"}]},
                    {"label":"퀴즈","children":[{"type":"card","children":[${quiz.path("root")}]}]}
                  ]}
                ]}}"""
            )

            val exact = WidgetInputs.describe(nested, json("""{"quizzes":{"root.1.t1.0.0":{"answers":{"q1":"O"}}}}"""), null, 1_200)!!
            val moved = WidgetInputs.describe(nested, json("""{"quizzes":{"root.5":{"answers":{"q1":"O"}}}}"""), null, 1_200)!!

            assertTrue(exact.contains("3문제 중 1문제 풂, 1문제 맞힘"), exact)
            assertEquals(exact, moved)
        }

        @Test
        fun `계산기는 입력칸의 이름·단위·선택지 이름과 화면의 결과를 쓴다`() {
            val calculator = json(
                """{"v":1,"id":"w_calc","title":"수액 주입 속도","state":{"volume":1000,"hours":8,"factor":20},
                "computed":{"mlh":"round(volume / hours, 1)","gtt":"round(volume * factor / (hours * 60))"},
                "root":{"type":"column","children":[
                  {"type":"slider","bind":"volume","min":50,"max":3000,"step":50,"label":"총 수액량","unit":"mL"},
                  {"type":"slider","bind":"hours","min":1,"max":24,"label":"주입 시간","unit":"시간"},
                  {"type":"choice","bind":"factor","label":"점적 계수","options":[{"label":"성인용 20","value":20},{"label":"미세 60","value":60}]},
                  {"type":"stat_grid","items":[{"label":"시간당","value":"{{mlh}} mL/h"},{"label":"분당 방울","value":"{{gtt}} gtt/min"}]}
                ]}}"""
            )
            val inputs = json("""{"state":{"volume":1500,"hours":10,"factor":60}}""")

            val text = WidgetInputs.describe(calculator, inputs, "수액 계산기 만들어줘", 1_200)!!

            assertEquals(
                """
                - 「수액 주입 속도」 위젯 (질문 "수액 계산기 만들어줘"의 답)
                  입력: 총 수액량 1500 mL · 주입 시간 10 시간 · 점적 계수 미세 60
                  화면의 결과: 시간당 150 mL/h · 분당 방울 150 gtt/min
                """.trimIndent(),
                text,
            )
        }

        @Test
        fun `체크리스트·스위치·글 입력은 고른 항목과 켬·끔, 쓴 글로 쓴다`() {
            val form = json(
                """{"v":1,"id":"w_form","title":"면접 준비","state":{"done":[],"night":false,"memo":"","multi":[]},
                "root":{"type":"column","children":[
                  {"type":"checklist","bind":"done","items":[{"id":"c1","label":"이력서"},{"id":"c2","label":"자기소개서"},{"id":"c3","label":"증명사진"}]},
                  {"type":"toggle","bind":"night","label":"야간 근무 가능"},
                  {"type":"text_input","bind":"memo","label":"메모","multiline":true},
                  {"type":"choice","bind":"multi","multiple":true,"label":"관심 분야","options":[{"label":"내과","value":"im"},{"label":"외과","value":"gs"},{"label":"소아과","value":"ped"}]}
                ]}}"""
            )
            val inputs = json("""{"state":{"done":["c1","c3"],"night":true,"memo":"면접은\n다음 주 <think>월요일</think>","multi":["gs","ped"],"unbound":5}}""")

            val text = WidgetInputs.describe(form, inputs, null, 1_200)!!

            assertEquals(
                """
                - 「면접 준비」 위젯
                  입력: 체크리스트 2/3 체크 (이력서, 증명사진) · 야간 근무 가능 켬 · 메모 "면접은 다음 주 월요일" · 관심 분야 외과, 소아과
                """.trimIndent(),
                text,
            )
        }

        @Test
        fun `말할 것이 없으면 null, 길면 자른다`() {
            assertNull(WidgetInputs.describe(quiz, json("""{"quizzes":{"root":{"answers":{},"index":0}}}"""), null, 1_200))
            assertNull(WidgetInputs.describe(quiz, json("""{"state":{"unbound":1}}"""), null, 1_200))
            assertNull(WidgetInputs.describe(json("""{"v":1}"""), json("""{"state":{"a":1}}"""), null, 1_200))

            val inputs = json("""{"quizzes":{"root":{"answers":{"q1":"X","q2":2,"q3":"ear"},"finished":true}}}""")
            val text = WidgetInputs.describe(quiz, inputs, null, 80)!!
            assertTrue(text.length in 70..80, text)
            assertTrue(text.endsWith("…"), text)
        }
    }
}
