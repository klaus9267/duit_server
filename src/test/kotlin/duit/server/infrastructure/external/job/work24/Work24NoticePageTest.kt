package duit.server.infrastructure.external.job.work24

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@DisplayName("Work24NoticePage 단위 테스트")
class Work24NoticePageTest {

    private lateinit var server: HttpServer
    private lateinit var page: Work24NoticePage
    private val requests = CopyOnWriteArrayList<String>()
    private val bodies = mutableMapOf<String, String>()
    private var status = 200

    @BeforeEach
    fun setUp() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/wk/a/b/1500/empDetailAuthView.do") { exchange ->
            val id = exchange.requestURI.query.substringAfter("wantedAuthNo=").substringBefore('&')
            requests += id
            exchange.sendResponseHeaders(status, 0)
            // 앞부분만 읽고 끊으면 나머지를 쓰다가 연결이 끊긴다
            runCatching { exchange.responseBody.use { it.write(bodies.getValue(id).toByteArray()) } }
        }
        server.start()
        page = Work24NoticePage("http://${server.address.hostString}:${server.address.port}")
    }

    @AfterEach
    fun tearDown() = server.stop(0)

    private fun alert(message: String) =
        "<html><body><form id=\"frm\"></form></body></html><script>\nvar msgStr = '$message';\nalert(msgStr);\nhistory.back(-1);\n</script>"

    private val notice = "<html><head><title>채용정보 상세</title></head><body>" + "공고 ".repeat(100_000) +
        "$(querySelector).text(\"마감/비공개\"); var msgStr = '비공개로 설정된 정보입니다.';</body></html>"

    @Test
    fun `비공개, 마감, 없는 공고의 안내문이면 닫힌 공고`() {
        bodies["K1"] = alert("비공개로 설정된 정보입니다.")
        bodies["K2"] = alert("마감된 채용정보입니다.")
        bodies["K3"] = alert("해당 구인인증번호의 상세 내역이 없습니다.")
        bodies["K4"] = notice
        bodies["K5"] = alert("로그인 후 이용해 주세요.")

        assertEquals(listOf(true, true, true, false, false), (1..5).map { page.isClosed("K$it") })
    }

    @Test
    fun `열린 공고는 하루 안에 다시 보지 않고, 닫힌 공고는 다시 열렸는지 매번 본다`() {
        bodies["K1"] = notice
        bodies["K2"] = alert("비공개로 설정된 정보입니다.")
        repeat(2) {
            assertFalse(page.isClosed("K1"))
            assertTrue(page.isClosed("K2"))
        }
        assertEquals(listOf("K1", "K2", "K2"), requests)

        page.forgetExcept(setOf("K2"))
        page.isClosed("K1")
        assertEquals("K1", requests.last())
    }

    @Test
    fun `화면을 읽지 못하면 열린 공고로 두고 다음에 다시 본다`() {
        bodies["K1"] = alert("비공개로 설정된 정보입니다.")
        status = 503
        assertFalse(page.isClosed("K1"))

        status = 200
        assertTrue(page.isClosed("K1"))

        server.stop(0)
        assertFalse(page.isClosed("K1"))
    }
}
