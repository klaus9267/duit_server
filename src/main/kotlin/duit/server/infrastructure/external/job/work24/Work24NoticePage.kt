package duit.server.infrastructure.external.job.work24

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * 지원자가 고용24에서 여는 공고 화면.
 *
 * 목록·상세 API 는 회사가 비공개로 돌린 공고도 계속 주지만 화면은 공고 대신 안내문만 준다. 안내문은 1KB 남짓이고
 * 공고 화면은 300KB 가 넘으므로 앞부분만 읽고 끊는다. 열려 있던 공고는 하루에 한 번만 다시 본다.
 */
@Component
class Work24NoticePage(
    @Value("\${api.work24.notice-base-url:$BASE_URL}") private val baseUrl: String = BASE_URL,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    private val openSince = ConcurrentHashMap<String, Instant>()

    companion object {
        private const val BASE_URL = "https://www.work24.go.kr"
        private const val HEAD_BYTES = 4_096
        private val RECHECK_AFTER: Duration = Duration.ofHours(23)
        private val CLOSED_MESSAGES = listOf(
            "비공개로 설정된 정보입니다",
            "마감된 채용정보입니다",
            "해당 구인인증번호의 상세 내역이 없습니다",
        )

        private fun path(wantedAuthNo: String): String =
            "/wk/a/b/1500/empDetailAuthView.do?wantedAuthNo=$wantedAuthNo&infoTypeCd=VALIDATION&infoTypeGroup=tb_workinfoworknet"

        fun url(wantedAuthNo: String): String = BASE_URL + path(wantedAuthNo)
    }

    /** 화면을 읽지 못했거나 처음 보는 안내문이면 열린 공고로 둔다 */
    fun isClosed(wantedAuthNo: String): Boolean {
        val now = Instant.now()
        if (openSince[wantedAuthNo]?.plus(RECHECK_AFTER)?.isAfter(now) == true) return false

        val head = runCatching { readHead(wantedAuthNo) }
            .onFailure { log.warn("Work24 공고 화면 확인 실패 (열린 공고로 둠): wantedAuthNo={}, {}", wantedAuthNo, it.toString()) }
            .getOrNull() ?: return false
        val closed = CLOSED_MESSAGES.any { "msgStr = '$it" in head }
        if (closed) openSince.remove(wantedAuthNo) else openSince[wantedAuthNo] = now
        return closed
    }

    fun forgetExcept(wantedAuthNos: Set<String>) {
        openSince.keys.retainAll(wantedAuthNos)
    }

    private fun readHead(wantedAuthNo: String): String? {
        val request = HttpRequest.newBuilder(URI(baseUrl + path(wantedAuthNo))).timeout(Duration.ofSeconds(10)).build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
        return response.body().use { body ->
            body.readNBytes(HEAD_BYTES).toString(Charsets.UTF_8).takeIf { response.statusCode() == 200 }
        }
    }
}
