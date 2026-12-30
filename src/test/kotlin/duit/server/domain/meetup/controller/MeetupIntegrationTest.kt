package duit.server.domain.meetup.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.entity.AlarmType.MEETUP_ANSWERED
import duit.server.domain.alarm.entity.AlarmType.MEETUP_CANCELLED
import duit.server.domain.alarm.entity.AlarmType.MEETUP_INVITED
import duit.server.domain.alarm.entity.AlarmType.MEETUP_SETTLED
import duit.server.domain.meetup.service.MeetupService
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("/api/v1/meetups - 친구와 약속")
class MeetupIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var meetupService: MeetupService

    private var me: Long = 0
    private var sua: Long = 0
    private var yujin: Long = 0

    /** 내 친구 목록에서 두 사람을 가리키는 번호 */
    private var suaId: Long = 0
    private var yujinId: Long = 0
    private val date = LocalDate.now().plusDays(8)

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        sua = createUser("수아")
        yujin = createUser("유진")
        suaId = createFriendship(me, sua).first
        yujinId = createFriendship(me, yujin).first
        call(PUT, "/api/v1/my-profile", me, mapOf("name" to "강채린"))
        call(PUT, "/api/v1/my-profile", sua, mapOf("name" to "정수아"))
    }

    @Test
    fun `물어본 친구에게만 누가 언제 볼지 물었는지 보인다`() {
        plan(friendIds = listOf(suaId), extra = mapOf("freeFromMinute" to 840)).andExpect(status().isOk)

        val asked = invitations(sua).single()
        assertThat(asked["date"].textValue()).isEqualTo("$date")
        assertThat(asked["settled"].booleanValue()).isFalse()
        assertThat(asked["freeFromMinute"].intValue()).isEqualTo(840)
        assertThat(asked["freeUntilMinute"].isNull).isTrue()
        assertThat(asked["name"].textValue()).isEqualTo("강채린")
        assertThat(asked["friendId"]).isEqualTo(call(GET, "/api/v1/friends", sua).json().single()["id"])
        assertThat(asked["answer"].isNull).isTrue()
        assertThat(invitations(yujin)).isEmpty()

        assertThat(hosting().single()["guests"].single()["name"].textValue()).isEqualTo("정수아")
        assertNotices(sua, MEETUP_INVITED)
        assertNotices(yujin)
    }

    @Test
    fun `답은 바꿀 수 있고, 바뀔 때만 물어본 사람에게 알린다`() {
        plan(friendIds = listOf(suaId, yujinId))
        val invitation = invitations(sua).single()["id"].longValue()

        listOf("YES", "YES", "NO").forEach { answer(sua, invitation, it).andExpect(status().isNoContent) }

        assertThat(answers()).containsExactly("NO", "null")
        assertThat(invitations(sua).single()["answer"].textValue()).isEqualTo("NO")
        assertNotices(me, MEETUP_ANSWERED, MEETUP_ANSWERED)
        assertThat(messagesTo(me).map { it.title }).containsExactly("정수아님이 좋대요", "정수아님은 어렵대요")
    }

    @Test
    fun `같은 요청을 되풀이해도 한 번만 알리고 답이 남는다`() {
        repeat(2) { plan(friendIds = listOf(suaId, yujinId)).andExpect(status().isOk) }
        answer(sua, invitations(sua).single()["id"].longValue(), "YES")

        val planned = plan(friendIds = listOf(suaId, yujinId)).json()

        assertThat(planned["guests"].map { it["answer"].asText() }).containsExactly("YES", "null")
        listOf(sua, yujin).forEach { assertNotices(it, MEETUP_INVITED) }
    }

    @Test
    fun `부른 친구를 바꾸면 새로 부른 친구에게 묻고, 온다던 친구를 빼면 알린다`() {
        val minji = createUser("민지")
        val minjiId = createFriendship(me, minji).first
        plan(friendIds = listOf(suaId, yujinId))
        answer(sua, invitations(sua).single()["id"].longValue(), "YES")

        plan(friendIds = listOf(minjiId)).andExpect(status().isOk)

        assertThat(listOf(sua, yujin, minji).map { invitations(it).size() }).containsExactly(0, 0, 1)
        assertNotices(minji, MEETUP_INVITED)
        assertNotices(sua, MEETUP_INVITED, MEETUP_CANCELLED)
        assertNotices(yujin, MEETUP_INVITED)
    }

    @Test
    fun `물어본 것을 약속으로 적으면 어렵다던 친구만 빼고 알린다`() {
        plan(friendIds = listOf(suaId, yujinId))
        answer(sua, invitations(sua).single()["id"].longValue(), "YES")
        answer(yujin, invitations(yujin).single()["id"].longValue(), "NO")

        plan(friendIds = listOf(suaId, yujinId), settled = true).andExpect(status().isOk)

        assertThat(invitations(sua).single()["settled"].booleanValue()).isTrue()
        assertThat(answers()).containsExactly("YES", "NO")
        assertNotices(sua, MEETUP_INVITED, MEETUP_SETTLED)
        assertNotices(yujin, MEETUP_INVITED)
    }

    @Test
    fun `취소하면 모두에게서 사라지고, 만나는 줄 아는 친구에게만 알린다`() {
        plan(friendIds = listOf(suaId, yujinId))
        answer(sua, invitations(sua).single()["id"].longValue(), "YES")

        repeat(2) { call(DELETE, "$MEETUPS/$date", me).andExpect(status().isNoContent) }

        assertThat(hosting()).isEmpty()
        assertThat(invitations(sua)).isEmpty()
        assertNotices(sua, MEETUP_INVITED, MEETUP_CANCELLED)
        assertNotices(yujin, MEETUP_INVITED)
    }

    @Test
    fun `친구를 끊으면 주고받은 약속은 사라지고, 내가 적어 둔 날은 남는다`() {
        plan(friendIds = listOf(suaId), settled = true)
        val invitation = invitations(sua).single()["id"].longValue()

        call(POST, "/api/v1/user-blocks", me, mapOf("friendId" to suaId)).andExpect(status().isNoContent)

        assertThat(invitations(sua)).isEmpty()
        answer(sua, invitation, "NO").andExpect(status().isNotFound)
        assertThat(hosting().single()["guests"]).isEmpty()
        plan(friendIds = listOf(suaId)).andExpect(status().isConflict)
    }

    @Test
    fun `남에게 온 약속에는 답할 수 없다`() {
        plan(friendIds = listOf(suaId))
        val invitation = invitations(sua).single()["id"].longValue()

        listOf(yujin, me).forEach { answer(it, invitation, "YES").andExpect(status().isNotFound) }

        assertThat(answers()).containsExactly("null")
    }

    @Test
    fun `지난 날, 1년 넘게 남은 날, 거꾸로 된 시각, 아무도 고르지 않은 것은 받지 않는다`() {
        val today = LocalDate.now()
        listOf(today.minusDays(1), today.plusYears(1).plusDays(1)).forEach {
            plan(friendIds = listOf(suaId), date = it).andExpect(status().isBadRequest)
        }
        plan(friendIds = listOf(suaId), extra = mapOf("freeFromMinute" to 900, "freeUntilMinute" to 840)).andExpect(status().isBadRequest)
        plan(friendIds = listOf(suaId), extra = mapOf("freeFromMinute" to 1440)).andExpect(status().isBadRequest)
        plan(friendIds = emptyList()).andExpect(status().isBadRequest)
        plan(friendIds = listOf(suaId), date = today).andExpect(status().isOk)
    }

    @Test
    fun `날짜가 지난 약속은 보이지 않고 지워진다`() {
        plan(friendIds = listOf(suaId), date = LocalDate.now())

        meetupService.deletePast()
        assertThat(hosting()).hasSize(1)

        assertThat(meetupService.deletePast(LocalDate.now().plusDays(1))).isGreaterThanOrEqualTo(1)
        assertThat(hosting()).isEmpty()
        assertThat(invitations(sua)).isEmpty()
    }

    private fun plan(
        friendIds: List<Long>,
        settled: Boolean = false,
        date: LocalDate = this.date,
        extra: Map<String, Any> = emptyMap(),
    ): ResultActions = call(PUT, "$MEETUPS/$date", me, mapOf("friendIds" to friendIds, "settled" to settled) + extra)

    private fun answer(userId: Long, invitationId: Long, answer: String): ResultActions =
        call(PUT, "$MEETUPS/invitations/$invitationId/answer", userId, mapOf("answer" to answer))

    private fun hosting(): JsonNode = call(GET, MEETUPS, me).andExpect(status().isOk).json()["hosting"]

    private fun invitations(userId: Long): JsonNode = call(GET, MEETUPS, userId).andExpect(status().isOk).json()["invited"]

    private fun answers(): List<String> = hosting().single()["guests"].map { it["answer"].asText() }

    private fun assertNotices(userId: Long, vararg types: AlarmType) {
        assertThat(messagesTo(userId).map { it.type }).isEqualTo(types.toList())
    }

    companion object {
        private const val MEETUPS = "/api/v1/meetups"
    }
}
