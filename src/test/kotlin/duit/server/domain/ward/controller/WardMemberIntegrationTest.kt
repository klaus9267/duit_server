package duit.server.domain.ward.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.ward.service.WardCleanupService
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.time.YearMonth

@DisplayName("/api/v1/ward - 병동에서 나가기와 내보내기, 병동 사람과 친구 하기")
class WardMemberIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var wardCleanupService: WardCleanupService

    @Autowired
    private lateinit var dutyDayRepository: DutyDayRepository

    private val ward by lazy { WardClient(objectMapper, ::call) }
    private val month = YearMonth.now()
    private var yerin: Long = 0
    private var harin: Long = 0
    private lateinit var token: String

    @BeforeEach
    fun setUp() {
        yerin = createUser("예린")
        harin = createUser("하린")
        token = ward.open(yerin)
        ward.upload(yerin, month, "강예린" to "D D", "김하린" to "E E", "임수아" to "N N").andExpect(status().isOk)
        ward.join(token, harin, "김하린").andExpect(status().isOk)
    }

    @Nested
    @DisplayName("나가기")
    inner class Leave {

        @Test
        fun `나가면 병동에서 내 근무가 사라지고 달력은 그대로 남으며, 코드로 다시 들어온다`() {
            repeat(2) { leave(harin).andExpect(status().isNoContent) }

            assertThat(ward.mine(harin)["ward"].isNull).isTrue()
            assertThat(names(yerin)).containsExactly("강예린", "임○아")
            assertThat(calendar(harin)).containsExactly("E", "E")

            assertThat(ward.join(token, harin, "김하린").andExpect(status().isOk).json()["ward"]["me"]["inRoster"].booleanValue()).isFalse()
            assertThat(names(yerin)).containsExactly("강예린", "김하린", "임○아")
        }

        @Test
        fun `들어갔다 나오기를 되풀이하며 아직 들어오지 않은 사람의 이름을 알아내지 못한다`() {
            val yujin = createUser("유진")
            repeat(5) {
                ward.join(token, yujin, "임${it}아").andExpect(status().isOk)
                leave(yujin).andExpect(status().isNoContent)
            }

            ward.join(token, yujin, "임수아").andExpect(status().isTooManyRequests).andExpect(header().exists("Retry-After"))
            ward.join(token, createUser("수아"), "임수아").andExpect(status().isOk)
        }

        @Test
        fun `병동을 맡고 있으면 이어서 맡을 사람을 골라야 나간다`() {
            val me = memberId(yerin)

            leave(yerin).andExpect(status().isBadRequest)
            leave(yerin, successorId = me).andExpect(status().isBadRequest)
            leave(yerin, successorId = Long.MAX_VALUE).andExpect(status().isNotFound)
            leave(yerin, successorId = memberId(harin)).andExpect(status().isNoContent)

            val seen = ward.mine(harin)["ward"]
            assertThat(seen["me"]["owner"].booleanValue()).isTrue()
            assertThat(seen["members"]).hasSize(1)
        }

        @Test
        fun `마지막 사람이 나가면 병동이 없어지고, 같은 이름으로 다시 만들 수 있다`() {
            leave(harin).andExpect(status().isNoContent)
            leave(yerin).andExpect(status().isNoContent)

            call(GET, "/api/v1/wards/open/$token", null).andExpect(status().isNotFound)
            ward.create(harin, myName = "김하린").andExpect(status().isCreated)
        }
    }

    @Nested
    @DisplayName("맡기기")
    inner class HandOver {

        @Test
        fun `나가지 않고 맡기면 둘 다 병동에 남고, 병동 일은 새로 맡은 사람만 한다`() {
            val seen = handOver(yerin, memberId(harin)).andExpect(status().isOk).json()["ward"]

            assertThat(seen["me"]["owner"].booleanValue()).isFalse()
            assertThat(owners(harin)).containsExactly("김하린")
            val rules = mapOf("approvalRequired" to true, "openUpload" to true)
            call(PUT, "/api/v1/ward/rules", yerin, rules).andExpect(status().isForbidden)
            call(PUT, "/api/v1/ward/rules", harin, rules).andExpect(status().isOk)

            // 응답을 받지 못해 다시 보내도 그대로고, 새로 맡은 사람이 되돌려 줄 수 있다
            handOver(yerin, memberId(harin)).andExpect(status().isOk)
            handOver(harin, memberId(yerin)).andExpect(status().isOk)
            assertThat(owners(harin)).containsExactly("강예린")
        }

        @Test
        fun `병동을 맡은 사람만 병동에 있는 다른 사람에게 맡긴다`() {
            val sua = createUser("수아").also { ward.join(token, it, "임수아").andExpect(status().isOk) }

            handOver(harin, memberId(sua)).andExpect(status().isForbidden)
            handOver(yerin, memberId(yerin)).andExpect(status().isBadRequest)
            handOver(yerin, Long.MAX_VALUE).andExpect(status().isNotFound)
            assertThat(owners(yerin)).containsExactly("강예린")
        }

        private fun handOver(userId: Long, memberId: Long): ResultActions = call(PUT, "/api/v1/ward/owner", userId, mapOf("memberId" to memberId))

        private fun owners(userId: Long): List<String> =
            ward.mine(userId)["ward"]["members"].filter { it["owner"].booleanValue() }.map { it["name"].textValue() }
    }

    @Nested
    @DisplayName("내보내기")
    inner class Expel {

        @Test
        fun `내보낸 사람은 가린 이름으로 남고, 열린 초대로 와도 확인을 거친다`() {
            repeat(2) { expel(yerin, memberIdOfHarin).andExpect(status().isNoContent) }

            assertThat(names(yerin)).containsExactly("강예린", "김○린", "임○아")
            assertThat(ward.mine(harin)["ward"].isNull).isTrue()
            assertThat(ward.mine(harin)["request"].isNull).isTrue()
            assertThat(ward.mine(yerin)["ward"]["requests"]).isEmpty()
            assertThat(calendar(harin)).containsExactly("E", "E")

            assertThat(ward.join(token, harin, "김하린").andExpect(status().isOk).json()["ward"].isNull).isTrue()
            assertThat(ward.mine(yerin)["ward"]["requests"].single()["inRoster"].booleanValue()).isTrue()
        }

        @Test
        fun `병동을 맡은 사람만 하고, 나를 내보낼 수는 없다`() {
            expel(harin, memberId(yerin)).andExpect(status().isForbidden)
            expel(yerin, memberId(yerin)).andExpect(status().isBadRequest)
        }

        private val memberIdOfHarin by lazy { memberId(harin) }

        private fun expel(userId: Long, memberId: Long): ResultActions = call(DELETE, "/api/v1/ward/members/$memberId", userId)
    }

    @Nested
    @DisplayName("병동 사람과 친구 하기")
    inner class Befriend {

        @Test
        fun `요청하고 거둘 수 있고, 상대가 받으면 친구가 된다`() {
            assertThat(request(yerin, harin).andExpect(status().isOk).json()["friendId"].isNull).isTrue()
            val requestId = member(yerin, harin)["friendRequestId"].longValue()
            call(DELETE, "/api/v1/friend-requests/$requestId", yerin).andExpect(status().isNoContent)
            assertThat(member(yerin, harin)["friendRequestId"].isNull).isTrue()

            request(yerin, harin).andExpect(status().isOk)
            assertThat(request(harin, yerin).andExpect(status().isOk).json()["friendId"].isNull).isFalse()

            val friendId = member(yerin, harin)["friendId"].longValue()
            assertThat(call(GET, "/api/v1/friends", yerin).json().single()["id"].longValue()).isEqualTo(friendId)
            assertThat(member(yerin, harin)["friendRequestId"].isNull).isTrue()
            assertThat(member(yerin, yerin)["friendId"].isNull).isTrue()
        }

        @Test
        fun `나와 다른 병동 사람에게는 요청하지 못한다`() {
            val yujin = createUser("유진")

            request(yerin, yerin).andExpect(status().isBadRequest)
            call(POST, "/api/v1/ward/members/${memberId(yerin)}/friend-request", yujin).andExpect(status().isNotFound)
        }

        @Test
        fun `가까이 있는 사람이 같은 병동이면 병동 이름이 보인다`() {
            val yujin = createUser("유진")
            val codes = listOf(harin, yujin).map { look(it)["code"].textValue() }

            val people = look(yerin, codes)["people"].associate { it["code"].textValue() to it["wardName"].textValue() }

            assertThat(codes.map(people::get)).containsExactly("72병동", null)
        }

        private fun look(userId: Long, codes: List<String> = emptyList()): JsonNode =
            call(POST, "/api/v1/nearby", userId, mapOf("codes" to codes)).andExpect(status().isOk).json()

        private fun request(userId: Long, otherId: Long): ResultActions =
            call(POST, "/api/v1/ward/members/${memberId(otherId)}/friend-request", userId)

        private fun member(viewer: Long, userId: Long): JsonNode =
            ward.mine(viewer)["ward"]["members"].single { it["memberId"].longValue() == memberId(userId) }
    }

    @Test
    fun `아무도 없는 병동, 1년 넘은 근무표와 거기에만 있던 사람, 답이 없던 요청을 지운다`() {
        val yujin = createUser("유진")
        call(PUT, "/api/v1/ward/rules", yerin, mapOf("approvalRequired" to true, "openUpload" to true)).andExpect(status().isOk)
        ward.join(token, yujin, "최유진").andExpect(status().isOk)
        val later = LocalDateTime.now().plusMonths(14)

        wardCleanupService.deleteUnused(later)

        assertThat(ward.mine(yerin)["ward"]["months"]).isEmpty()
        assertThat(ward.mine(yujin)["request"].isNull).isTrue()
        assertThat(count("ward_people")).isEqualTo(2)
        // 달력에 옮긴 근무는 남는다
        assertThat(calendar(harin)).containsExactly("E", "E")

        listOf(yerin, harin).forEach { call(DELETE, "/api/v1/users", it).andExpect(status().isNoContent) }
        wardCleanupService.deleteUnused()
        assertThat(count("ward_people")).isZero()
    }

    private fun count(table: String): Int = transactionTemplate.execute {
        entityManager.createNativeQuery("SELECT COUNT(*) FROM $table t JOIN wards w ON w.id = t.ward_id WHERE w.hospital = :hospital")
            .setParameter("hospital", ward.hospital).singleResult as Number
    }!!.toInt()

    private fun leave(userId: Long, successorId: Long? = null): ResultActions =
        call(POST, "/api/v1/ward/leave", userId, mapOf("successorId" to successorId))

    private fun memberId(userId: Long): Long = ward.mine(userId)["ward"]["me"]["memberId"].longValue()

    private fun names(userId: Long): List<String> = ward.roster(userId, month)["people"].map { it["name"].textValue() }

    private fun calendar(userId: Long): List<String> =
        dutyDayRepository.findDutyDays(listOf(userId), month.atDay(1), month.atEndOfMonth()).sortedBy { it.date }.map { it.typeId }
}
