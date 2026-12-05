package duit.server.infrastructure.external.job.alio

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
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 잡알리오(공공기관 채용정보) 진행 중 공고에서 간호사 공고를 수집한다.
 *
 * 목록 API 한 번(1,000건/페이지)에 본문 필드가 모두 있어 상세 API 는 부르지 않는다. 진행 중 공고는 500건 안팎이라
 * 동기화 한 번에 호출 1회로 끝난다 (개발계정 일일 한도 1,000회). 첨부파일은 `dtlRecrContUrl` 인 잡알리오 공고 페이지에서 받는다.
 * 고용24 필드 구조에 맞춰 저장해 기존 클라이언트가 그대로 보여 줄 수 있게 한다.
 */
@Component
class AlioJobFetcher(
    @Value("\${api.alio.service-key:}") private val serviceKey: String,
    private val restClient: RestClient = defaultRestClient(),
) : JobFetcher {

    override val sourceType = SourceType.ALIO

    private val logger = LoggerFactory.getLogger(AlioJobFetcher::class.java)
    private val objectMapper = jacksonObjectMapper()

    companion object {
        const val BASE_URL = "https://apis.data.go.kr/1051000/recruitment"
        const val EXTERNAL_ID_PREFIX = "ALIO-"
        const val POSTING_URL_PREFIX = "https://job.alio.go.kr/recruitview.do?idx="
        const val NURSE_JOB_NAME = "간호사"
        private const val PAGE_SIZE = 1_000
        private const val MAX_PAGES = 20
        private const val MAX_RETRIES = 2
        private const val RETRY_BACKOFF_MILLIS = 500L
        private const val SUCCESS_CODE = 200

        private fun defaultRestClient(): RestClient = RestClient.builder()
            .baseUrl(BASE_URL)
            .requestFactory(
                JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build())
                    .apply { setReadTimeout(Duration.ofSeconds(30)) }
            )
            .build()
    }

    override fun fetchAll(): JobFetchBatch {
        if (serviceKey.isBlank()) {
            logger.warn("ALIO service key is not configured. Skipping fetch.")
            return JobFetchBatch(emptyList(), emptySet(), isCompleteSnapshot = false)
        }

        val snapshot = fetchOngoing()
        val postings = snapshot.items
            .filter { AlioNurseClassifier.isNurseRecruitment(it.recrutPbancTtl, it.aplyQlfcCn) }
            .mapNotNull(::toFetchResult)

        logger.info("ALIO 수집 완료: 진행 중={}, 간호사 공고={}, complete={}", snapshot.items.size, postings.size, snapshot.isComplete)
        return JobFetchBatch(
            postings = postings,
            activeExternalIds = postings.mapTo(mutableSetOf(), JobFetchResult::externalId),
            isCompleteSnapshot = snapshot.isComplete,
        )
    }

    private data class OngoingSnapshot(val items: List<AlioListResponse.Recruitment>, val isComplete: Boolean)

    /** 진행 중 공고 전체. 페이지 실패, total 변경·누락, 중복·빈 ID 가 있으면 불완전한 snapshot 으로 표시한다 */
    private fun fetchOngoing(): OngoingSnapshot {
        val items = mutableListOf<AlioListResponse.Recruitment>()
        val totals = mutableSetOf<Long>()
        var failed = false
        var pageNo = 1

        while (true) {
            val page = fetchPage(pageNo)
            val total = page?.totalCount
            if (page == null || total == null) {
                failed = true
                break
            }
            totals += total
            val rows = page.result.orEmpty()
            items += rows
            if (items.size >= total) break
            if (rows.isEmpty() || pageNo >= MAX_PAGES) {
                failed = true
                break
            }
            pageNo++
        }

        val uniqueIds = items.mapNotNullTo(mutableSetOf()) { it.recrutPblntSn }
        val isComplete = !failed &&
            totals.size == 1 &&
            uniqueIds.size == items.size &&
            uniqueIds.size.toLong() == totals.single()
        if (!isComplete) {
            logger.warn("ALIO snapshot 불완전: fetched={}, uniqueIds={}, totals={}, failed={}", items.size, uniqueIds.size, totals, failed)
        }
        return OngoingSnapshot(items, isComplete)
    }

    private fun fetchPage(pageNo: Int): AlioListResponse? {
        repeat(MAX_RETRIES + 1) { attempt ->
            try {
                return requestPage(pageNo)
            } catch (e: Exception) {
                if (attempt == MAX_RETRIES) {
                    // 요청 URL 이 담긴 예외 메시지에서 인증키를 가린다
                    logger.warn("ALIO list page {} 실패: {}", pageNo, e.toString().replace(serviceKey, "****"))
                    return null
                }
                Thread.sleep(RETRY_BACKOFF_MILLIS * (attempt + 1))
            }
        }
        return null
    }

    private fun requestPage(pageNo: Int): AlioListResponse {
        val body = restClient.get()
            .uri { builder ->
                builder.path("/list")
                    .queryParam("serviceKey", "{serviceKey}")
                    .queryParam("resultType", "json")
                    .queryParam("ongoingYn", "Y")
                    .queryParam("numOfRows", PAGE_SIZE)
                    .queryParam("pageNo", pageNo)
                    .build(serviceKey)
            }
            .retrieve()
            .body(String::class.java)

        val response = objectMapper.readValue<AlioListResponse>(requireNotNull(body) { "ALIO 응답 본문이 비어 있음" })
        check(response.resultCode == SUCCESS_CODE) { "ALIO 응답 오류: ${response.resultCode} ${response.resultMsg}" }
        return response
    }

    private fun toFetchResult(item: AlioListResponse.Recruitment): JobFetchResult? {
        val serialNumber = item.recrutPblntSn ?: return null
        val expiresAt = parseDate(item.pbancEndYmd)

        return JobFetchResult(
            externalId = "$EXTERNAL_ID_PREFIX$serialNumber",
            isActive = expiresAt?.let { !it.toLocalDate().isBefore(LocalDate.now()) } ?: true,
            detail = JobPostingWork24Detail(
                jobsNm = NURSE_JOB_NAME,
                wantedTitle = item.recrutPbancTtl.trimToNull(),
                receiptCloseDt = item.pbancEndYmd.trimToNull(),
                expiresAt = expiresAt,
                postedAt = parseDate(item.pbancBgngYmd),
                empTpNm = item.hireTypeNmLst.splitList()?.joinToString(", "),
                collectPsncnt = item.recrutNope?.takeIf { it > 0 }?.toString(),
                enterTpNm = item.recrutSeNm.trimToNull(),
                eduNm = item.acbgCondNmLst.splitList()?.joinToString(", "),
                certificate = item.aplyQlfcCn.trimToNull(),
                pfCond = item.prefCondCn.trimToNull(),
                etcPfCond = item.prefCn.trimToNull(),
                selMthd = item.scrnprcdrMthdExpln.trimToNull(),
                workRegion = item.workRgnNmLst.splitList()?.joinToString(", "),
                dtlRecrContUrl = "$POSTING_URL_PREFIX$serialNumber",
                regionCd = item.workRgnLst.splitList()?.joinToString(","),
                empTpCd = item.hireTypeLst.splitList()?.joinToString(","),
            ),
            company = CompanyFetchResult(corpNm = item.instNm.trimToNull()),
        )
    }

    private fun parseDate(value: String?): LocalDateTime? =
        value.trimToNull()?.let {
            runCatching { LocalDate.parse(it, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay() }.getOrNull()
        }

    private fun String?.trimToNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private fun String?.splitList(): List<String>? =
        this?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)?.takeIf(List<String>::isNotEmpty)
}
