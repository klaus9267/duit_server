package duit.server.infrastructure.external.volunteer.vms

import duit.server.domain.volunteer.dto.source.VolunteerDetail
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.service.classify.VolunteerRegions
import duit.server.domain.volunteer.service.classify.VolunteerText
import duit.server.infrastructure.external.volunteer.ExternalCallPacer
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.time.Duration
import java.time.LocalDate

/**
 * VMS 모집글 공개 페이지(`recruitView.do?seq=`)에서 API 에 없는 값을 읽는다: 활동·모집 기간, 봉사활동처, 활동주기,
 * 봉사지역, 인원, 대면 여부, 나이·성별·자격요건·사전교육, 본문.
 *
 * - 1초에 한 건씩만 읽는다 (관련 분류의 새 공고만 읽어 하루 수십 건).
 * - 담당자 이름·이메일·연락처 줄(contact-banner)과 참여자 목록은 읽지 않는다. 본문 속 이메일은 가린다. 연락처는 VMS 센터 대표번호를 쓴다.
 */
@Component
class VmsRecruitPageClient(
    private val restClient: RestClient = defaultRestClient(),
    private val pacer: ExternalCallPacer = ExternalCallPacer(CALL_INTERVAL_MILLIS),
) {
    fun fetchDetail(seq: String): VolunteerDetailResult {
        require(seq.all(Char::isDigit)) { "VMS 모집글 번호가 아닙니다: $seq" }
        pacer.await()
        val response = try {
            restClient.get()
                .uri("$PAGE_PATH?seq={seq}", seq)
                .header(HttpHeaders.USER_AGENT, USER_AGENT)
                .retrieve()
                .toEntity(ByteArray::class.java)
        } catch (e: HttpClientErrorException) {
            if (e.statusCode == HttpStatus.NOT_FOUND) return VolunteerDetailResult.Missing
            throw e
        }
        val body = response.body ?: return VolunteerDetailResult.Missing
        val charset = response.headers.contentType?.charset ?: Charsets.UTF_8
        return parse(String(body, charset))?.let(VolunteerDetailResult::Found) ?: VolunteerDetailResult.Missing
    }

    companion object {
        const val BASE_URL = "https://www.vms.or.kr"
        private const val PAGE_PATH = "/partspace/recruitView.do"
        private const val CALL_INTERVAL_MILLIS = 1_000L
        private const val USER_AGENT = "Mozilla/5.0 (compatible; dutyit-volunteer-sync/1.0)"

        private val PERIOD = Regex("""(\d{4}-\d{2}-\d{2})\s*~\s*(\d{4}-\d{2}-\d{2})?""")
        private val COUNTS = Regex("""(\d+)\s*명\s*/\s*(\d+)\s*명""")
        private val AGES = Regex("""(\d+)\s*세\s*~\s*(\d+)\s*세""")
        private val ADDRESS_SEARCH = Regex("""addressSearch\(\s*'([^']*)'""")
        private val WHITESPACE = Regex("""\s+""")
        private val EMPTY_VALUES = setOf("", "-", "없음", "해당없음")

        /**
         * HttpURLConnection 으로 읽는다. vms.or.kr 은 keep-alive 로 답하는데, JDK HttpClient 가 그 연결을 다시 쓰면 응답이 오지 않아
         * 읽기 제한 시간까지 멈춘다 (운영에서 두 번에 한 번, HTTP/1.1·2 모두). HttpURLConnection 은 같은 연결을 문제없이 다시 쓴다.
         * GET 리다이렉트는 HttpURLConnection 이 따라간다.
         */
        private fun defaultRestClient(): RestClient = RestClient.builder()
            .baseUrl(BASE_URL)
            .requestFactory(
                SimpleClientHttpRequestFactory().apply {
                    setConnectTimeout(Duration.ofSeconds(5))
                    setReadTimeout(Duration.ofSeconds(20))
                }
            )
            .build()

        /** 모집글 페이지 → 상세. 모집글 표가 없으면(삭제된 글) null */
        fun parse(html: String): VolunteerDetail? {
            val document = Jsoup.parse(html, BASE_URL)
            val summary = document.selectFirst("table.eval-kv") ?: return null
            val facts = pairs(summary) + pairs(document.selectFirst("table.tbl-basic"))

            val (activityStart, activityEnd) = period(facts["활동기간"])
            val (recruitStart, recruitEnd) = period(facts["모집기간"])
            val area = facts["봉사지역"]
            val counts = facts["필요/신청 인원"]?.let(COUNTS::find)
            val ages = facts["봉사자연령"]?.let(AGES::find)
            val schedule = facts["활동주기"]
            val address = document.select("script").asSequence()
                .mapNotNull { ADDRESS_SEARCH.find(it.data())?.groupValues?.get(1)?.trim() }
                .firstOrNull(String::isNotBlank)

            return VolunteerDetail(
                organizationName = facts["봉사활동처"],
                serviceField = facts["활동분야"],
                region = VolunteerRegions.ofText(area) ?: VolunteerRegions.ofText(address),
                sigungu = VolunteerRegions.sigunguOf(area) ?: VolunteerRegions.sigunguOf(address),
                place = facts["봉사장소"],
                address = address,
                recruitStartDate = recruitStart,
                recruitEndDate = recruitEnd,
                activityStartDate = activityStart,
                activityEndDate = activityEnd,
                scheduleText = schedule,
                recurring = schedule?.let { !it.startsWith("비정기") && it.startsWith("정기") },
                online = facts["활동유형"]?.let { it.contains("비대면") },
                recruitCount = counts?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 },
                appliedCount = counts?.groupValues?.get(2)?.toIntOrNull(),
                minAge = ages?.groupValues?.get(1)?.toIntOrNull(),
                maxAge = ages?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it < 100 },
                gender = facts["봉사자성별"]?.takeUnless { it == "공통" || it == "무관" },
                targetGroup = facts["봉사대상"],
                requirements = facts["자격요건"],
                preTraining = facts["사전교육"],
                content = content(document),
                closed = document.selectFirst(".page-head .badge")?.text()?.let { it.contains("완료") || it.contains("마감") } == true,
            )
        }

        /** th → 바로 다음 td 의 글자. 값이 없거나 "-" 면 뺀다 */
        private fun pairs(table: Element?): Map<String, String> =
            table?.select("th")?.mapNotNull { header ->
                val value = header.nextElementSibling()?.takeIf { it.tagName() == "td" }?.text()?.let(::clean)
                value?.takeUnless { it in EMPTY_VALUES }?.let { clean(header.text()) to it }
            }?.toMap() ?: emptyMap()

        private fun period(text: String?): Pair<LocalDate?, LocalDate?> {
            val match = text?.let(PERIOD::find) ?: return null to null
            val start = runCatching { LocalDate.parse(match.groupValues[1]) }.getOrNull()
            val end = match.groupValues[2].takeIf(String::isNotEmpty)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            return start to end
        }

        private fun content(document: Document): String? {
            val board = document.selectFirst("div.board-content")?.clone() ?: return null
            board.select("p.note-warn, script, style").remove()
            board.select("br").after("\n")
            board.select("p, li, tr, h1, h2, h3, h4, div").after("\n")
            return board.wholeText()
                .lines()
                .joinToString("\n") { it.replace('\u00a0', ' ').trim() }
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
                .takeIf(String::isNotEmpty)
                ?.let(VolunteerText::maskEmails)
        }

        private fun clean(text: String): String = WHITESPACE.replace(text, " ").trim()
    }
}
