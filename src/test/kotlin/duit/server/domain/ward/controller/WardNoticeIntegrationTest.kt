package duit.server.domain.ward.controller

import duit.server.domain.alarm.entity.AlarmType
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.YearMonth

@DisplayName("병동 알림")
class WardNoticeIntegrationTest : CommittedIntegrationTestSupport() {

    private val ward by lazy { WardClient(objectMapper, ::call) }
    private val month = YearMonth.now()
    private var yerin: Long = 0
    private var harin: Long = 0

    @BeforeEach
    fun setUp() {
        yerin = createUser("예린")
        harin = createUser("하린")
    }

    @Test
    fun `들어오고 싶어 하는 사람이 있으면 병동을 맡은 사람에게 가린 이름으로, 한 사람에 하루 한 번 알린다`() {
        val token = ward.open(yerin, approvalRequired = true)
        ward.upload(yerin, month, "김하린" to "D E").andExpect(status().isOk)

        ward.join(token, harin, "김하린").andExpect(status().isOk)
        call(DELETE, "/api/v1/ward/request", harin).andExpect(status().isNoContent)
        ward.join(token, harin, "김하린").andExpect(status().isOk)
        ward.join(token, createUser(), "최유진").andExpect(status().isOk)

        assertNotices(
            yerin, AlarmType.WARD_JOIN_REQUEST, linkOf(yerin),
            "김○린님이 들어오고 싶어 해요" to "72병동 · 근무표에 있는 이름이에요",
            "최○진님이 들어오고 싶어 해요" to "72병동 · 아는 사람인지 확인해 주세요",
        )
    }

    @Test
    fun `확인을 받아 들어오면 들어온 사람에게 알리고, 거절하면 알리지 않는다`() {
        val token = ward.open(yerin, approvalRequired = true)
        ward.upload(yerin, month, "김하린" to "D E").andExpect(status().isOk)
        val yujin = createUser("유진")
        val sua = createUser("수아")
        ward.join(token, harin, "김하린").andExpect(status().isOk)
        ward.join(token, yujin, "최유진").andExpect(status().isOk)
        ward.join(token, sua, "임수아").andExpect(status().isOk)
        val requestIds = ward.mine(yerin)["ward"]["requests"].associate { it["name"].textValue() to it["id"].longValue() }

        call(DELETE, "/api/v1/ward/requests/${requestIds["임수아"]}", yerin).andExpect(status().isNoContent)
        listOf("김하린", "최유진").forEach { call(POST, "/api/v1/ward/requests/${requestIds[it]}/accept", yerin).andExpect(status().isOk) }

        assertNotices(harin, AlarmType.WARD_JOINED, linkOf(harin), "72병동에 들어왔어요" to "근무 2칸이 달력에 채워졌어요")
        assertNotices(yujin, AlarmType.WARD_JOINED, linkOf(yujin), "72병동에 들어왔어요" to "이제 병동 사람들과 근무표를 함께 봐요")
        assertThat(messagesTo(sua)).isEmpty()
    }

    @Test
    fun `새 근무표는 모두에게, 바뀐 근무표는 내 근무가 달라진 사람에게만 알린다`() {
        val token = ward.open(yerin)
        val yujin = createUser("유진")
        val sua = createUser("수아")
        ward.join(token, harin, "김하린").andExpect(status().isOk)
        ward.join(token, yujin, "최유진").andExpect(status().isOk)
        ward.join(token, sua, "임수아").andExpect(status().isOk)
        call(PUT, "/api/v1/ward/membership", sua, mapOf("visibility" to "ALL", "rosterAlarm" to false)).andExpect(status().isOk)

        ward.upload(yerin, month, "강예린" to "D", "김하린" to "D E N", "임수아" to "D").andExpect(status().isOk)
        ward.upload(yerin, month, "강예린" to "E", "김하린" to "D N -", "임수아" to "E").andExpect(status().isOk)

        val (uploaded, changed) = "72병동 ${month.monthValue}월 근무표가".let { "$it 올라왔어요" to "$it 바뀌었어요" }
        assertNotices(harin, AlarmType.WARD_ROSTER, linkOf(harin, "/rosters/$month"), uploaded to "내 근무 3칸을 달력에 채웠어요", changed to "내 근무 2칸이 달라졌어요")
        assertNotices(yujin, AlarmType.WARD_ROSTER, linkOf(yujin, "/rosters/$month"), uploaded to "병동 사람들의 근무를 확인해 보세요")
        // 올린 사람과 새 근무표 알림을 끈 사람
        assertThat(messagesTo(yerin) + messagesTo(sua)).isEmpty()
    }

    @Test
    fun `나가지 않고 병동을 맡겨도 맡은 사람에게 한 번 알린다`() {
        val token = ward.open(yerin)
        ward.join(token, harin, "김하린").andExpect(status().isOk)
        val memberId = ward.mine(harin)["ward"]["me"]["memberId"].longValue()

        repeat(2) { call(PUT, "/api/v1/ward/owner", yerin, mapOf("memberId" to memberId)).andExpect(status().isOk) }

        assertNotices(harin, AlarmType.WARD_OWNER, linkOf(harin), "병동을 맡게 됐어요" to "72병동 · 들어올 사람을 확인하고 근무표를 맡길 수 있어요")
    }

    @Test
    fun `병동을 맡기고 나가면 맡은 사람에게 알린다`() {
        val token = ward.open(yerin)
        ward.join(token, harin, "김하린").andExpect(status().isOk)
        val successorId = ward.mine(harin)["ward"]["me"]["memberId"].longValue()

        call(POST, "/api/v1/ward/leave", yerin, mapOf("successorId" to successorId)).andExpect(status().isNoContent)

        assertNotices(harin, AlarmType.WARD_OWNER, linkOf(harin), "병동을 맡게 됐어요" to "72병동 · 들어올 사람을 확인하고 근무표를 맡길 수 있어요")
    }

    private fun linkOf(userId: Long, page: String = "") = "/ward$page?me=${ward.mine(userId)["ward"]["me"]["memberId"]}"

    /** [userId] 가 받은 알림이 [expected] (제목과 글) 뿐인지 본다. 커밋된 뒤에 따로 넣으므로 기다린다 */
    private fun assertNotices(userId: Long, type: AlarmType, link: String, vararg expected: Pair<String, String>) =
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            val notices = messagesTo(userId)
            assertThat(notices.map { it.title to it.body }).containsExactly(*expected)
            assertThat(notices).allSatisfy { assertThat(it.type to it.link).isEqualTo(type to link) }
        }
}
