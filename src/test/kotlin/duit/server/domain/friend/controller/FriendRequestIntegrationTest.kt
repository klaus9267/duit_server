package duit.server.domain.friend.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.alarm.entity.AlarmType
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("/api/v1/friend-requests, /api/v1/user-blocks - 요청과 차단")
class FriendRequestIntegrationTest : CommittedIntegrationTestSupport() {

    private var me: Long = 0
    private var sua: Long = 0
    private lateinit var myLink: String
    private lateinit var suaLink: String

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        sua = createUser("수아")
        call(PUT, "/api/v1/my-profile", me, mapOf("name" to "강채린"))
        call(PUT, "/api/v1/my-profile", sua, mapOf("name" to "윤수아"))
        myLink = manyLink(me)
        suaLink = manyLink(sua)
    }

    @Nested
    @DisplayName("요청")
    inner class Requests {

        @Test
        fun `보낸 사람과 받은 사람에게 서로의 이름이 보이고, 받으면 양쪽에서 사라진다`() {
            request(sua, myLink)

            val received = requests(me)["received"].single()
            assertThat(received["name"].textValue()).isEqualTo("윤수아")
            assertThat(requests(sua)["sent"].single()["name"].textValue()).isEqualTo("강채린")

            val friendId = call(POST, "$REQUESTS/${received["id"]}/accept", me).andExpect(status().isOk).json()["friendId"]
            assertThat(friends(me).single()["id"]).isEqualTo(friendId)
            assertThat(requests(me)["received"]).isEmpty()
            assertThat(requests(sua)["sent"]).isEmpty()
        }

        @Test
        fun `요청은 받는 사람에게, 친구가 된 것은 요청한 사람에게 알린다`() {
            request(sua, myLink)
            val asked = messagesTo(me).single()
            assertThat(asked.type).isEqualTo(AlarmType.FRIEND_REQUEST)
            assertThat(asked.title).isEqualTo("윤수아님이 친구가 되고 싶어 해요")
            assertThat(asked.link).isEqualTo("/friends/requests")

            call(POST, "$REQUESTS/${requests(me)["received"].single()["id"]}/accept", me).andExpect(status().isOk)

            val answered = messagesTo(sua).single()
            assertThat(answered.type).isEqualTo(AlarmType.FRIEND_ADDED)
            assertThat(answered.title).isEqualTo("강채린님과 친구가 됐어요")
            assertThat(answered.link).isEqualTo("/friends/${friends(sua).single()["id"]}")
            assertThat(messagesTo(me)).hasSize(1)
        }

        @Test
        fun `서로 요청하면 바로 친구가 된다`() {
            request(sua, myLink)

            assertThat(request(me, suaLink)["friendId"].isNull).isFalse()
            assertThat(friends(sua)).hasSize(1)
            assertThat(requests(me)).allSatisfy { assertThat(it).isEmpty() }
            assertThat(messagesTo(sua).map { it.type }).containsExactly(AlarmType.FRIEND_ADDED)
        }

        @Test
        fun `거절해도 보낸 사람에게는 기다리는 중으로 보이고, 거두고 다시 보내도 받은 사람에게 보이지 않는다`() {
            request(sua, myLink)
            val requestId = requests(me)["received"].single()["id"]

            repeat(2) { call(DELETE, "$REQUESTS/$requestId", me).andExpect(status().isNoContent) }
            assertThat(requests(me)["received"]).isEmpty()
            assertThat(requests(sua)["sent"]).hasSize(1)
            call(POST, "$REQUESTS/$requestId/accept", me).andExpect(status().isNotFound)

            call(DELETE, "$REQUESTS/$requestId", sua).andExpect(status().isNoContent)
            assertThat(requests(sua)["sent"]).isEmpty()
            request(sua, myLink)
            assertThat(requests(sua)["sent"]).hasSize(1)
            assertThat(requests(me)["received"]).isEmpty()
            assertThat(messagesTo(sua)).isEmpty()
            assertThat(messagesTo(me)).hasSize(1)
        }

        @Test
        fun `거절한 뒤에 내가 요청하면 상대의 답을 기다린다`() {
            request(sua, myLink)
            call(DELETE, "$REQUESTS/${requests(me)["received"].single()["id"]}", me)

            // 여기서 바로 친구가 되면 상대가 거절당했던 것을 모른 채 넘어가지만, 내 쪽에서 먼저 끝낸 요청을 되살리지 않는다
            assertThat(request(me, suaLink)["friendId"].isNull).isTrue()
            assertThat(requests(sua)["received"]).hasSize(1)
        }

        @Test
        fun `거둔 요청은 받을 수 없고, 보낸 사람이 스스로 받을 수도 없다`() {
            request(sua, myLink)
            val requestId = requests(me)["received"].single()["id"]

            call(POST, "$REQUESTS/$requestId/accept", sua).andExpect(status().isNotFound)
            call(DELETE, "$REQUESTS/$requestId", createUser()).andExpect(status().isNoContent)
            assertThat(requests(me)["received"]).hasSize(1)

            call(DELETE, "$REQUESTS/$requestId", sua)
            assertThat(requests(me)["received"]).isEmpty()
            call(POST, "$REQUESTS/$requestId/accept", me).andExpect(status().isNotFound)
        }
    }

    @Nested
    @DisplayName("차단")
    inner class Blocks {

        @Test
        fun `친구가 끊기고, 차단된 사람이 보낸 요청은 보낸 사람에게만 보인다`() {
            val (friendId, _) = createFriendship(me, sua)
            val before = manyLink(me)

            call(POST, BLOCKS, me, mapOf("friendId" to friendId)).andExpect(status().isNoContent)

            assertThat(friends(me)).isEmpty()
            assertThat(friends(sua)).isEmpty()
            assertThat(blocks(me).single()["name"].textValue()).isEqualTo("윤수아")
            assertThat(blocks(sua)).isEmpty()
            call(POST, "/api/v1/friend-links/open/$before/accept", sua).andExpect(status().isNotFound)
        }

        @Test
        fun `받은 요청에서 차단하면 그 요청도 사라지고, 차단을 풀면 다시 요청할 수 있다`() {
            request(sua, myLink)

            call(POST, BLOCKS, me, mapOf("friendRequestId" to requests(me)["received"].single()["id"])).andExpect(status().isNoContent)
            assertThat(requests(me)["received"]).isEmpty()

            val blockId = blocks(me).single()["id"]
            call(DELETE, "$BLOCKS/$blockId", sua).andExpect(status().isNoContent)
            assertThat(blocks(me)).hasSize(1)
            repeat(2) { call(DELETE, "$BLOCKS/$blockId", me).andExpect(status().isNoContent) }
            assertThat(blocks(me)).isEmpty()

            request(sua, myLink)
            assertThat(requests(me)["received"]).hasSize(1)
        }

        @Test
        fun `가리키는 번호가 없거나 둘이면 400, 내가 아는 사람이 아니면 404`() {
            val (friendId, notMine) = createFriendship(me, sua)
            request(createUser(), myLink)
            val requestId = requests(me)["received"].single()["id"]

            call(POST, BLOCKS, me, emptyMap<String, Long>()).andExpect(status().isBadRequest)
            call(POST, BLOCKS, me, mapOf("friendId" to friendId, "friendRequestId" to requestId)).andExpect(status().isBadRequest)
            call(POST, BLOCKS, me, mapOf("friendId" to notMine)).andExpect(status().isNotFound)
            call(POST, BLOCKS, sua, mapOf("friendRequestId" to requestId)).andExpect(status().isNotFound)
        }
    }

    private fun manyLink(userId: Long): String =
        call(POST, "/api/v1/friend-links", userId, mapOf("kind" to "MANY")).json()["url"].textValue().substringAfterLast('/')

    private fun request(userId: Long, token: String): JsonNode =
        call(POST, "/api/v1/friend-links/open/$token/accept", userId).andExpect(status().isOk).json()

    private fun requests(userId: Long): JsonNode = call(GET, REQUESTS, userId).andExpect(status().isOk).json()

    private fun friends(userId: Long): JsonNode = call(GET, "/api/v1/friends", userId).json()

    private fun blocks(userId: Long): JsonNode = call(GET, BLOCKS, userId).andExpect(status().isOk).json()

    companion object {
        private const val REQUESTS = "/api/v1/friend-requests"
        private const val BLOCKS = "/api/v1/user-blocks"
    }
}
