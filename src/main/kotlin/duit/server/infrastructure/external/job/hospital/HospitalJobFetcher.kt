package duit.server.infrastructure.external.job.hospital

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.infrastructure.external.job.JobFetcher
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.net.URI
import java.net.http.HttpClient
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 병원이 자기 채용 페이지에 올린 간호사 공고를 듀잇 서퍼에서 받는다.
 *
 * 서퍼가 병원 홈페이지·채용 사이트의 목록을 읽고, 간호사 공고인지 검토해 공개한 공고만 준다. 응답은 공개 중인 공고 전체(snapshot)다.
 * 서퍼가 수집을 멈췄거나 목록이 잘렸으면 complete=false 로 오고, 그때는 빠진 공고를 내리지 않는다.
 * 게시 중단 요청을 받은 공고는 withdrawn 으로 오며, 듀잇에서 지운다.
 * 바뀐 게 없으면 서퍼가 본문 없이 304 로 답하므로 직전 응답을 다시 쓴다.
 * 고용24 필드 구조에 맞춰 저장해 기존 클라이언트가 그대로 보여 줄 수 있게 한다.
 */
@Component
class HospitalJobFetcher(
    @Value("\${api.hospital-jobs.token:}") private val token: String,
    @Value("\${api.hospital-jobs.base-url:https://surfer.dutyit.net}") baseUrl: String,
    private val restClient: RestClient = defaultRestClient(baseUrl),
    /** 테스트에서 날짜를 고정할 때만 준다 */
    private val clock: Clock? = null,
) : JobFetcher {

    override val sourceType = SourceType.HOSPITAL

    private val logger = LoggerFactory.getLogger(HospitalJobFetcher::class.java)
    private val objectMapper = jacksonObjectMapper()

    @Volatile
    private var lastSnapshot: CachedSnapshot? = null

    private data class CachedSnapshot(val etag: String, val response: HospitalJobPostingsResponse)

    companion object {
        const val PATH = "/api/v1/hospital-job-postings"
        const val SCHEMA_VERSION = "hospital-job-postings-api.v1"
        const val NURSE_JOB_NAME = "간호사"
        const val UNTIL_FILLED = "채용시까지"
        const val ALWAYS_OPEN = "상시채용"
        private val ID_PATTERN = Regex("^HOSP-[0-9a-f]{24}$")
        private val REGION_CODE_PATTERN = Regex("^\\d{2}$")
        private val KST: ZoneId = ZoneId.of("Asia/Seoul")
        private const val MAX_RETRIES = 2
        private const val RETRY_BACKOFF_MILLIS = 500L
        private const val MAX_DUPLICATE_HINTS = 20
        private const val MAX_TITLE_LENGTH = 200

        /** 길이를 정하지 않은 VARCHAR 컬럼(고용형태·모집인원·급여·경력·회사명) */
        private const val MAX_SHORT_TEXT_LENGTH = 255

        /** dtl_recr_cont_url·home_pg 컬럼 길이 */
        private const val MAX_URL_LENGTH = 1000

        /** 인원을 밝히지 않는 자리표시(0명·00명·O명·○명) */
        private val HEADCOUNT_PLACEHOLDER = Regex("""(?<!\d)[0OＯ○◯]{1,3}\s*명|^[0OＯ○◯]+$""")

        /** 숫자만 있거나 처음 나오는 "N명" */
        private val HEADCOUNT = Regex("""^(\d{1,4})$|(?<!\d)(\d{1,4})\s*명""")

        /** java.net.URI 가 받지 않는 문자. 서퍼는 WHATWG URL 로 적어 쿼리에 남을 수 있다 */
        private val URL_UNSAFE_CHARACTERS = Regex("""[\s"<>\\^`{|}\[\]]|%(?![0-9A-Fa-f]{2})""")

        private fun defaultRestClient(baseUrl: String): RestClient = RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(
                JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build())
                    .apply { setReadTimeout(Duration.ofSeconds(30)) }
            )
            .build()
    }

    override fun fetchAll(): JobFetchBatch {
        if (token.isBlank()) {
            logger.warn("Hospital job postings token is not configured. Skipping fetch.")
            return JobFetchBatch(emptyList(), emptySet(), isCompleteSnapshot = false)
        }
        val response = fetchSnapshot()
            ?: return JobFetchBatch(emptyList(), emptySet(), isCompleteSnapshot = false)
        check(response.schemaVersion == SCHEMA_VERSION) { "병원 채용 공고 API 형식이 다름: ${response.schemaVersion}" }

        val today = clock?.let(LocalDate::now) ?: LocalDate.now()
        val removedIds = response.withdrawn.orEmpty().mapNotNullTo(mutableSetOf()) { it.id?.takeIf(ID_PATTERN::matches) }
        // 게시 중단과 공고에 함께 오면 지우는 쪽을 따른다
        val received = response.postings.orEmpty().filterNot { it.id in removedIds }
        val ids = received.map { it.id?.takeIf(ID_PATTERN::matches) }
        val postings = received.mapNotNull { toFetchResult(it, today) }
        val readIds = postings.mapTo(mutableSetOf(), JobFetchResult::externalId)
        // ID 는 있는데 다른 값을 읽지 못한 공고는 이번에 갱신하지 않되 내리지도 않는다. 보여 줄 기한이 지났다고 읽히면 내린다
        val unreadableIds = received
            .filter { it.id?.takeIf(ID_PATTERN::matches)?.let { id -> id !in readIds } == true }
            .filterNot { parseDate(it.visibleUntil)?.isBefore(today) == true }
            .mapNotNullTo(mutableSetOf()) { it.id }
        // ID 를 읽지 못했거나 같은 ID 가 두 번 오면 어떤 공고를 지켜야 할지 모르니 불완전한 snapshot 으로 둔다
        val isComplete = response.complete && ids.none { it == null } && ids.toSet().size == ids.size

        logger.info(
            "HOSPITAL 수집 완료: 공고={}, 읽지 못함={}, 게시 중단={}, complete={}, lastCollectedAt={}",
            postings.size,
            received.size - postings.size,
            removedIds.size,
            isComplete,
            response.lastCollectedAt,
        )
        return JobFetchBatch(
            postings = postings,
            activeExternalIds = postings.filter(JobFetchResult::isActive).mapTo(mutableSetOf(), JobFetchResult::externalId) + unreadableIds,
            isCompleteSnapshot = isComplete,
            removedExternalIds = removedIds,
        )
    }

    private fun fetchSnapshot(): HospitalJobPostingsResponse? {
        repeat(MAX_RETRIES + 1) { attempt ->
            try {
                return requestSnapshot()
            } catch (e: HttpClientErrorException) {
                // 토큰이 틀렸거나 서퍼가 요청을 막은 경우라 다시 보내도 같다. 응답 본문·헤더에는 토큰이 없다
                if (e.statusCode == HttpStatus.UNAUTHORIZED || e.statusCode == HttpStatus.FORBIDDEN) {
                    throw IllegalStateException("병원 채용 공고 API 인증 실패: ${e.statusCode.value()}")
                }
                logger.warn("HOSPITAL 공고 요청 거절: {}", e.statusCode.value())
                return null
            } catch (e: Exception) {
                if (attempt == MAX_RETRIES) {
                    logger.warn("HOSPITAL 공고 요청 실패: {}", e.toString().replace(token, "****"))
                    return null
                }
                Thread.sleep(RETRY_BACKOFF_MILLIS * (attempt + 1))
            }
        }
        return null
    }

    private fun requestSnapshot(): HospitalJobPostingsResponse {
        val cached = lastSnapshot
        val entity = restClient.get()
            .uri(PATH)
            .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
            .accept(MediaType.APPLICATION_JSON)
            .headers { headers -> cached?.let { headers.ifNoneMatch = listOf(it.etag) } }
            .retrieve()
            .toEntity(String::class.java)

        if (entity.statusCode == HttpStatus.NOT_MODIFIED) {
            return checkNotNull(cached) { "보낸 ETag 가 없는데 304 응답" }.response
        }
        check(entity.statusCode == HttpStatus.OK) { "병원 채용 공고 API 응답 상태: ${entity.statusCode.value()}" }
        val response = objectMapper.readValue<HospitalJobPostingsResponse>(
            requireNotNull(entity.body) { "병원 채용 공고 API 응답 본문이 비어 있음" }
        )
        lastSnapshot = entity.headers.eTag?.let { CachedSnapshot(it, response) }
        return response
    }

    private fun toFetchResult(posting: HospitalJobPostingsResponse.Posting, today: LocalDate): JobFetchResult? {
        val id = posting.id?.takeIf(ID_PATTERN::matches) ?: return null
        val title = posting.title.trimToNull()?.take(MAX_TITLE_LENGTH) ?: return null
        val url = webUrl(posting.url) ?: webUrl(posting.listUrl) ?: return null
        val hospital = posting.hospital ?: return null
        val hospitalName = hospital.name.trimToNull() ?: return null
        val visibleUntil = parseDate(posting.visibleUntil) ?: return null
        val details = posting.details ?: HospitalJobPostingsResponse.Details()

        val firstSeenOn = posting.firstSeenAt.trimToNull()
            ?.let { runCatching { Instant.parse(it).atZone(KST).toLocalDate() }.getOrNull() }
            ?: today
        // 접수 시작일이 처음 본 날보다 늦어도 공고는 그 전에 올라와 있었다
        val applicationStart = parseDate(posting.applicationStart)
        val knownPostedOn = parseDate(posting.postedOn) ?: applicationStart
        val postedOn = minOf(knownPostedOn ?: firstSeenOn, firstSeenOn)
        val applicationEnd = parseDate(posting.applicationEnd)
        val receiptCloseDt = applicationEnd?.format(DateTimeFormatter.BASIC_ISO_DATE)
            ?: when (posting.deadlineKind) {
                "until_filled" -> UNTIL_FILLED
                "always_open" -> ALWAYS_OPEN
                else -> null
            }

        return JobFetchResult(
            externalId = id,
            isActive = !visibleUntil.isBefore(today),
            detail = JobPostingWork24Detail(
                jobsNm = NURSE_JOB_NAME,
                wantedTitle = title,
                relJobsNm = posting.nurseRoles.joined(),
                jobCont = listOfNotNull(details.workplace.trimToNull()?.let { "근무지: $it" }, details.duties.trimToNull())
                    .joinToString("\n")
                    .ifEmpty { null },
                receiptCloseDt = receiptCloseDt,
                expiresAt = applicationEnd?.atStartOfDay(),
                // 마감보다 늦은 시작일은 잘못 적힌 날이라 모르는 것으로 둔다
                applicationStartOn = applicationStart?.takeUnless { applicationEnd != null && it.isAfter(applicationEnd) },
                postedAt = postedOn.atStartOfDay(),
                postedAtEstimated = knownPostedOn == null,
                empTpNm = posting.employmentTypes.joined()?.take(MAX_SHORT_TEXT_LENGTH),
                collectPsncnt = headcount(details.headcount),
                salTpNm = details.salary.trimToNull()?.take(MAX_SHORT_TEXT_LENGTH),
                enterTpNm = posting.careerLevels.joined()?.take(MAX_SHORT_TEXT_LENGTH),
                certificate = details.requirements.trimToNull(),
                pfCond = details.preferences.trimToNull(),
                selMthd = details.selectionSteps.trimToNull(),
                rcptMthd = details.applyMethod.trimToNull(),
                submitDoc = details.documents.trimToNull(),
                workRegion = posting.workplace?.let(::addressOf) ?: hospital.address.trimToNull() ?: hospital.region.trimToNull(),
                workdayWorkhrCont = details.workSchedule.trimToNull(),
                dtlRecrContUrl = url,
                // 시도 코드 2자리. 근무지역 필터가 앞자리로 고른다
                regionCd = (if (posting.workplace == null) hospital.regionCode else posting.workplace.regionCode)
                    ?.takeIf(REGION_CODE_PATTERN::matches),
            ),
            company = CompanyFetchResult(
                corpNm = hospitalName.take(MAX_SHORT_TEXT_LENGTH),
                corpAddr = hospital.address.trimToNull(),
                homePg = webUrl(hospital.homepage),
            ),
            duplicateHintIds = posting.sameAsDuitPostingIds.orEmpty()
                .filter { it > 0 }
                .take(MAX_DUPLICATE_HINTS)
                .toSet(),
        )
    }

    private fun addressOf(workplace: HospitalJobPostingsResponse.Workplace): String? =
        workplace.address.trimToNull()
            ?: listOfNotNull(workplace.region.trimToNull(), workplace.name.trimToNull()).joinToString(" ").ifEmpty { null }

    /** 웹은 모집인원 뒤에 "명"을 붙이고 앱은 숫자일 때만 붙이므로, 다른 출처처럼 1 이상의 숫자만 넘긴다 */
    private fun headcount(value: String?): String? {
        val text = value.trimToNull()?.replace(Regex("""(?<=\d),(?=\d{3})"""), "") ?: return null
        if (HEADCOUNT_PLACEHOLDER.containsMatchIn(text)) return null
        return HEADCOUNT.find(text)?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty)
            ?.toIntOrNull()?.takeIf { it > 0 }?.toString()
    }

    private fun parseDate(value: String?): LocalDate? =
        value.trimToNull()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** http(s) 주소만 받고, URI 가 거부하는 문자는 퍼센트 인코딩한다. 컬럼보다 길면 버린다 */
    private fun webUrl(value: String?): String? {
        val raw = value.trimToNull() ?: return null
        val authorityEnd = raw.indexOf("://").takeIf { it >= 0 }
            ?.let { start -> raw.indexOfAny(charArrayOf('/', '?', '#'), start + 3).takeIf { it >= 0 } ?: raw.length }
            ?: return null
        val encoded = raw.substring(0, authorityEnd) + URL_UNSAFE_CHARACTERS.replace(raw.substring(authorityEnd)) { match ->
            match.value.toByteArray(Charsets.UTF_8).joinToString("") { "%%%02X".format(it) }
        }
        return runCatching { URI(encoded) }.getOrNull()
            ?.takeIf { (it.scheme == "https" || it.scheme == "http") && !it.host.isNullOrBlank() }
            ?.let { encoded }
            ?.takeIf { it.length <= MAX_URL_LENGTH }
    }

    private fun List<String>?.joined(): String? =
        this?.mapNotNull { it.trimToNull() }?.distinct()?.joinToString(", ")?.ifEmpty { null }

    private fun String?.trimToNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)
}
