package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SelectionSchedule
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertTimeoutPreemptively
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("SelectionScheduleReader 단위 테스트")
class SelectionScheduleReaderTest {

    /** 2027년 1월 5일 화요일 */
    private val closesOn = LocalDate.of(2027, 1, 5)

    private fun read(text: String, closesOn: LocalDate = this.closesOn): SelectionSchedule? =
        SelectionScheduleReader.read(text.trimIndent(), closesOn)

    /** "1/8" 은 마감일이 있는 해, 그날보다 앞이면 다음 해의 날이다 */
    private fun schedule(document: String? = null, interview: String? = null, until: String? = null, final: String? = null) =
        SelectionSchedule(day(document), day(interview), day(until), day(final))

    private fun day(text: String?): LocalDate? = text?.split('/')?.map(String::toInt)
        ?.let { (month, day) -> LocalDate.of(if (month == 12) 2026 else 2027, month, day) }

    @Nested
    @DisplayName("공고에 적는 모양")
    inner class Written {

        @Test
        fun `한 줄에 하나씩 적은 일정`() {
            assertThat(
                read(
                    """
                    ○ 1차 서류심사(채용예정인원의 7배수)
                    ○ 2차 면접시험(서류전형 합격자)

                    <일정>
                    서류심사 합격자 발표 : 2027.01.14.(목)
                    면접심사 : 2027.01.20.(수)
                    최종합격자발표 : 2027.01.25.(월)
                    임용예정일자 : 2027.02.01.(월)
                    ※ 일정은 사정에 따라 바뀔 수 있음
                    """
                )
            ).isEqualTo(schedule("1/14", "1/20", final = "1/25"))
        }

        @Test
        fun `무엇의 발표인지 적지 않으면 단락의 제목을 따른다`() {
            assertThat(
                read(
                    """
                    ○ (1차) 서류전형
                    - 지원서 접수: 2026. 12. 24.(목) ~ 2027. 1. 5.(화) 10:00까지
                    - 접수방법: 채용 사이트에서 온라인 접수
                    - 자격요건 충족자 선발
                    - 합격자 발표: 2027. 1. 5.(화) 17:00 예정

                    ○ (2차) 면접전형
                    - 면접일시: 2027. 1. 12.(화) 10:00 예정
                    - 블라인드 면접 실시
                    - 면접전형 60점 미만 시 불합격

                    ○ 최종합격자 결정
                    - 면접전형(100점 만점 기준) 가점 포함한 점수가 60점 이상인 자 중 고득점 순
                    - 합격자 발표: 2027. 1. 13.(수)
                    - 임용예정일: 2027. 2. 1.(월)
                    """
                )
            ).isEqualTo(schedule("1/5", "1/12", final = "1/13"))
        }

        @Test
        fun `필기시험이 끼어 있고 면접 날은 아직 정하지 않은 공고`() {
            assertThat(
                read(
                    """
                    [서류전형]
                    ㅇ 합격자 선발 방법
                    - 지원 요건을 갖췄는지 확인
                    ㅇ 주의사항
                    - 면접전형 시 기재한 내용에 대한 증빙서류를 제출하여야 하며, 미제출 시 불이익을 받을 수 있음
                    ㅇ 합격자 발표 예정일: 2027.1.28.

                    [필기전형]
                    ㅇ 국가고시 성적 발표 후 별도 안내 기간(2027.2.17. ~ 2.23. 예정) 내 성적증명서 제출
                    ㅇ 합격자 발표 예정일: 2027.3.2.

                    [면접전형]
                    ㅇ 전형 예정일: 3월 2주~3주 중
                    ㅇ 필기전형 합격자에 한하여 일정 및 장소 개별 안내
                    ㅇ 최종합격자 선발
                    - 점수가 같으면 다음 순서대로 우선 선발
                    ㅇ 합격자 발표 예정일: 2027.3.22.

                    [합격자 등록 및 임용]
                    - 등록 기간: 2027.3.22. ~ 2027.3.26.
                    ㅇ 임용 예정일: 2027.4.1. ~ (순차 임용)
                    """
                )
            ).isEqualTo(schedule("1/28", final = "3/22"))
        }

        @Test
        fun `차례의 이름을 괄호에 적고 날짜를 줄표 뒤에 적은 일정`() {
            assertThat(
                read(
                    """
                    O 1차(서류전형) 공고 - 2026.12.21.(월)~ 2027. 1. 5.(화) 12:00
                      서류전형 심사 - 2027. 1. 7.(목)
                      서류전형합격자 발표 - 2027. 1. 8.(금)
                    O 2차(면접시험) - 2027. 1.12.(화)
                      60%미만 불합격 처리
                      면접합격자발표일 - 2027. 1.14.(목)
                    """
                )
            ).isEqualTo(schedule("1/8", "1/12", final = "1/14"))
        }

        @Test
        fun `한 문장에 이어 적은 일정`() {
            assertThat(read("서류전형 → 면접전형 → 신체검사 (서류합격 발표 2027.01.11, 면접 2027.01.26, 면접합격 발표 2027.01.29)"))
                .isEqualTo(schedule("1/11", "1/26", final = "1/29"))
            assertThat(read("서류 전형 발표 2027-01-06, 면접 전형 2027-01-11, 임용 예정 2027-02-01"))
                .isEqualTo(schedule("1/6", "1/11"))
            assertThat(read("서류 전형 → 면접 전형 → 채용검진. 1차 면접은 2027년 1월 8일 예정. 입사 후 3개월 수습"))
                .isEqualTo(schedule(interview = "1/8"))
            assertThat(read("서류심사(합격자 2027년 2월 2일 개별 통보), 1차 합격자 대상 2차 면접, 최종 합격자 개별 연락"))
                .isEqualTo(schedule("2/2"))
        }

        @Test
        fun `연도가 없으면 요일이 맞는 날로 읽는다`() {
            assertThat(
                read(
                    """
                    - 접수기간: 2026. 12. 21.(월) ~ 12. 27.(일) 17시까지
                    - 서류합격자 발표: 12. 28.(월) 예정
                    - 면접전형: 12. 29.(화) 예정
                    - 최종합격자 발표: 1. 4.(월) 예정
                    """,
                    closesOn = LocalDate.of(2026, 12, 27),
                )
            ).isEqualTo(schedule("12/28", "12/29", final = "1/4"))
        }

        @Test
        fun `앞에 적힌 접수와 뒤에 적힌 입사는 넘긴다`() {
            assertThat(
                read(
                    """
                    10) 채용일정 :
                     - 1차 서류 접수기간 : 2026년 12월 22일(화)~2027년 1월 5일(화)까지, 15일간
                     - 서류합격자 발표 : 2027년 1월 6일(수)
                     - 2차 공개 면접 : 2027년 1월 7일(목) 예정
                     - 근무시작일 : 2027년 2월 1일(월) 이후
                    """
                )
            ).isEqualTo(schedule("1/6", "1/7"))
        }

        @Test
        fun `정하지 않은 단계는 비워 둔다`() {
            assertThat(read("서류 전형 발표 2027.1.15., 면접 전형(일정 미정), 임용 예정 2027.1.29."))
                .isEqualTo(schedule("1/15"))
            assertThat(read("서류전형 → 면접 → 최종합격. 서류 합격자 발표 2027.01.15, 면접 2027년 1월 중, 최종 합격자 발표 2027년 2월 중"))
                .isEqualTo(schedule("1/15"))
        }
    }

    @Nested
    @DisplayName("무엇의 날인지")
    inner class Meaning {

        @ParameterizedTest
        @ValueSource(
            strings = [
                "면접대상자 발표 : 2027.1.8",
                "면접 일정 및 장소 개별 안내 : 2027.1.8",
                "서류전형 합격자 발표 및 면접 일정 안내 : 2027.1.8",
                "1차(서류) 합격자 공고 : 2027.1.8",
                "서류전형 결과 개별통보 : 2027.1.8",
            ]
        )
        fun `면접 대상자나 면접 일정을 알리는 날은 서류 발표다`(text: String) {
            assertThat(read(text)).isEqualTo(schedule("1/8"))
        }

        @Test
        fun `며칠에 걸친 면접`() {
            val twoDays = schedule(interview = "1/14", until = "1/15")
            assertThat(read("면접일 : 2027. 1. 14.(목) ~ 1. 15.(금)")).isEqualTo(twoDays)
            assertThat(read("면접 : 1월 14일(목)~15일(금)")).isEqualTo(twoDays)
            assertThat(read("면접 : 1월 14일, 15일")).isEqualTo(twoDays)
            assertThat(read("면접 : 1월 14일, 20일")).describedAs("이어지지 않은 이틀은 직종마다 다른 날일 수 있다").isNull()
            assertThat(read("면접 : 2027.1.11 ~ 2027.1.22")).describedAs("날이 아니라 기간").isNull()
        }

        @Test
        fun `면접이 여러 차례면 처음 면접과 마지막 결과를 읽는다`() {
            assertThat(read("1차 면접 : 2027.1.8\n1차 면접 합격자 발표 : 2027.1.11\n2차 면접 : 2027.1.15\n2차 면접 합격자 발표 : 2027.1.20"))
                .isEqualTo(schedule(interview = "1/8", final = "1/20"))
            assertThat(read("실무면접 : 2027.1.8, 임원면접 : 2027.1.15")).isEqualTo(schedule(interview = "1/8"))
        }

        @Test
        fun `직종마다 날이 다르면 읽지 않는다`() {
            assertThat(read("간호사 면접 : 2027.1.8\n행정직 면접 : 2027.1.11\n최종 발표 : 2027.1.20")).isEqualTo(schedule(final = "1/20"))
        }

        @Test
        fun `다른 단락의 날짜는 읽지 않는다`() {
            assertThat(read("○ 서류전형\n- 자격 확인\n○ 기타사항\n- 합격자 발표 : 2027.1.20")).isNull()
            assertThat(read("○ 필기전형\n- 합격자 발표 : 2027.1.20")).isNull()
            assertThat(read("○ 전형방법 : 서류전형 → 면접전형\n- 합격자 발표 : 2027.1.20")).isNull()
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "면접 합격자 서류 제출 : 2027.1.20",
                "면접 후 2027.1.20 개별 통보",
                "최종합격자 개별통보 2027.2.1 입사",
                "서류전형 합격자 개별 통보, 2027.1.12 면접",
                "일정 : 2027.1.8 서류 발표 - 2027.1.12 면접",
                "면접 통보 : 2027.1.8",
                "면접 : 추후 공지, 입사일 2027.2.1",
                "면접결과에 따라 2027.2.1 근무",
                "행사일시 : 2027.1.9(토) 현장면접",
            ]
        )
        fun `어느 날인지 확실하지 않으면 읽지 않는다`(text: String) {
            assertThat(read(text)).isNull()
        }
    }

    @Nested
    @DisplayName("믿을 수 없는 날짜")
    inner class Doubtful {

        @ParameterizedTest
        @ValueSource(
            strings = [
                "2027년 1월 중", "2027.1.20경", "2027년 1월 20일 이후", "2027.1.20 ~", "1월 20일부터", "2027.1.20까지",
                "2027년 1월 3주", "1.20", "2027.1.20(화)", "2027.2.30",
            ]
        )
        fun `날을 정하지 않았거나 요일이 다르거나 없는 날`(date: String) {
            assertThat(read("면접 : $date")).isNull()
        }

        @Test
        fun `시각 뒤의 말은 날짜와 상관없다`() {
            assertThat(read("최종합격자 발표 : 2027.1.20(수) 17시 이후")).isEqualTo(schedule(final = "1/20"))
            assertThat(read("면접 : 2027.1.20(수) 10:00까지 도착")).isEqualTo(schedule(interview = "1/20"))
        }

        @Test
        fun `마감 전의 날짜가 있으면 지난 공고의 글로 보고 모두 읽지 않는다`() {
            assertThat(read("1차 서류전형 합격자 발표 : 2026. 12. 22(화)\n2차 면접시험 : 2027. 1. 12(화)")).isNull()
            assertThat(read("서류 발표 2027.1.8, 최종 발표 2027.9.30")).describedAs("너무 먼 날").isNull()
        }

        @Test
        fun `단계의 순서가 맞지 않으면 읽지 않는다`() {
            assertThat(read("서류 발표 2027.1.20, 면접 2027.1.12")).isNull()
        }

        @Test
        fun `이상하게 긴 글도 오래 붙잡지 않는다`() {
            val long = listOf("면접(".repeat(3_000), "서류전형 합격자 ".repeat(1_000) + "2027.1.8", "2027.1.8,".repeat(1_000), "1".repeat(9_000), " ".repeat(9_000))
            assertTimeoutPreemptively(Duration.ofSeconds(2)) { long.forEach { read(it) } }
        }
    }

    @Nested
    @DisplayName("공고에서 읽기")
    inner class Posting {

        private fun posting(expiresAt: LocalDateTime?, fill: JobPosting.() -> Unit) =
            JobPosting(wantedAuthNo = "K1", expiresAt = expiresAt).apply(fill)

        @Test
        fun `날짜를 읽은 첫 칸을 쓴다`() {
            val posting = posting(closesOn.atTime(23, 59, 59)) {
                selMthd = "서류, 면접"
                jobCont = "면접일정 : 2027.1.8. 15시"
                etcHopeCont = "면접 : 2027.1.20"
            }
            assertThat(SelectionScheduleReader.read(posting)).isEqualTo(schedule(interview = "1/8"))
        }

        @Test
        fun `글에 남은 표기를 글자로 바꿔 읽는다`() {
            val posting = posting(closesOn.atTime(18, 0)) { selMthd = "면접&nbsp;:&nbsp;2027.1.14&#40;목&#41;" }
            assertThat(SelectionScheduleReader.read(posting)).isEqualTo(schedule(interview = "1/14"))
        }

        @Test
        fun `마감일이 없으면 읽지 않는다`() {
            assertThat(SelectionScheduleReader.read(posting(null) { selMthd = "면접 : 2027.1.14" })).isNull()
        }
    }
}
