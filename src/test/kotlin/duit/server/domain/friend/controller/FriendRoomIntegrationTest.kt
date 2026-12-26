package duit.server.domain.friend.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.friend.service.FriendCleanupService
import duit.server.support.CommittedIntegrationTestSupport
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
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("/api/v1/friend-rooms - 여럿이 한꺼번에 친구 되기")
class FriendRoomIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var friendCleanupService: FriendCleanupService

    private var host: Long = 0
    private var sua: Long = 0
    private var yujin: Long = 0

    @BeforeEach
    fun setUp() {
        host = createNamed("하윤지")
        sua = createNamed("윤수아")
        yujin = createNamed("최유진")
    }

    @Nested
    @DisplayName("들어가기")
    inner class Entering {

        @Test
        fun `번호를 넣으면 누가 연 어떤 방인지 보이고, 들어가면 연 사람에게도 보인다`() {
            val room = openRoom()
            join(room, sua)
            join(room, createNamed("장하은"))

            val preview = find(room["code"].textValue(), yujin).andExpect(status().isOk).json()

            assertThat(preview["name"].textValue()).isEqualTo("입사 동기")
            assertThat(preview["hostName"].textValue()).isEqualTo("하윤지")
            assertThat(preview["memberCount"].intValue()).isEqualTo(3)
            assertThat(preview["memberNames"].map(JsonNode::textValue)).containsExactly("하윤지", "윤수아", "장하은")
            assertThat(preview["joined"].booleanValue()).isFalse()

            val mine = join(room, yujin).andExpect(status().isOk).json()
            assertThat(mine["hosting"].booleanValue()).isFalse()
            assertThat(mine["members"].single { it["me"].booleanValue() }["name"].textValue()).isEqualTo("최유진")
            assertThat(get(room, host).names()).containsExactly("하윤지", "윤수아", "장하은", "최유진")
            // 응답을 받지 못해 다시 눌러도 한 번만 들어간다
            assertThat(join(room, yujin).json()["members"]).hasSize(4)
        }

        @Test
        fun `QR 은 로그인하지 않아도 어떤 방인지 보이고, 방에 없는 사람은 안을 볼 수 없다`() {
            val room = openRoom()

            assertThat(call(GET, "$ROOMS/open/${room.token()}", null).andExpect(status().isOk).json()["hostName"].textValue()).isEqualTo("하윤지")
            get(room, sua).andExpect(status().isNotFound)
            call(POST, "$ROOMS/open/${room.token()}/join", null).andExpect(status().isUnauthorized)
        }

        @Test
        fun `10분이 지났거나 새 방을 열어 닫힌 방에는 들어갈 수 없다`() {
            val first = openRoom()
            join(first, sua)
            val second = openRoom()

            assertThat(get(first, sua).json()["status"].textValue()).isEqualTo("CLOSED")
            join(first, yujin).andExpect(status().isNotFound)
            find(first["code"].textValue(), yujin).andExpect(status().isNotFound)

            expire(second)
            find(second["code"].textValue(), yujin).andExpect(status().isNotFound)
            call(GET, "$ROOMS/open/${second.token()}", null).andExpect(status().isNotFound)
        }

        @Test
        fun `번호를 다섯 번 틀리면 잠시 쉬고, 다른 사람은 그대로 넣을 수 있다`() {
            val code = openRoom()["code"].textValue()
            val wrong = if (code == "0000") "0001" else "0000"

            repeat(5) { find(wrong, sua).andExpect(status().isNotFound) }

            find(code, sua).andExpect(status().isTooManyRequests).andExpect(header().exists("Retry-After"))
            find(code, yujin).andExpect(status().isOk)
            find("12a4", yujin).andExpect(status().isBadRequest)
        }

        @Test
        fun `나를 차단한 사람의 방은 없는 방으로 보이고, 내가 차단한 사람의 방에는 들어갈 수 없다`() {
            val room = openRoom()
            block(host, sua)
            block(yujin, host)

            find(room["code"].textValue(), sua).andExpect(status().isNotFound)
            join(room, sua).andExpect(status().isNotFound)
            join(room, yujin).andExpect(status().isConflict)
        }
    }

    @Nested
    @DisplayName("나가기와 내보내기")
    inner class Leaving {

        @Test
        fun `스스로 나가거나 연 사람이 내보낼 수 있고, 남을 내보낼 수는 없다`() {
            val room = openRoom()
            listOf(sua, yujin).forEach { join(room, it) }
            val suaId = get(room, host).memberId("윤수아")
            val yujinId = get(room, host).memberId("최유진")

            remove(room, suaId, yujin)
            assertThat(get(room, host).names()).hasSize(3)

            repeat(2) { remove(room, yujinId, yujin) }
            remove(room, suaId, host)
            assertThat(get(room, host).names()).containsExactly("하윤지")
            get(room, sua).andExpect(status().isNotFound)
        }

        @Test
        fun `연 사람이 나가면 방이 닫힌다`() {
            val room = openRoom()
            join(room, sua)

            remove(room, get(room, host).memberId("하윤지"), host)

            assertThat(get(room, sua).json()["status"].textValue()).isEqualTo("CLOSED")
            join(room, yujin).andExpect(status().isNotFound)
        }
    }

    @Nested
    @DisplayName("모두 친구 되기")
    inner class Completing {

        @Test
        fun `방에 있는 모두가 서로 친구가 되고 저마다 그룹이 생긴다`() {
            val (already, _) = createFriendship(host, sua)
            val room = openRoom("  26년  입사 동기 ")
            listOf(sua, yujin).forEach { join(room, it) }

            val done = complete(room).andExpect(status().isOk).json()

            assertThat(done["status"].textValue()).isEqualTo("COMPLETED")
            listOf(host, sua, yujin).forEach { person ->
                val friendIds = friends(person).map { it["id"].longValue() }
                val group = groups(person).single()
                assertThat(friendIds).hasSize(2)
                assertThat(group["name"].textValue()).isEqualTo("26년 입사 동기")
                assertThat(group["gathering"].booleanValue()).isTrue()
                assertThat(group["friendIds"].map(JsonNode::longValue)).containsExactlyInAnyOrderElementsOf(friendIds)
                assertThat(get(room, person).json()["groupId"]).isEqualTo(group["id"])
            }
            assertThat(friends(host).map { it["id"].longValue() }).contains(already)
            assertThat(friends(yujin).first()["shares"].map(JsonNode::booleanValue)).containsExactly(true, true, false, false)
            // 다시 눌러도 그룹이 또 생기지 않고, 끝난 방에는 더 들어올 수 없다
            complete(room, done).andExpect(status().isOk)
            assertThat(groups(host)).hasSize(1)
            join(room, createUser()).andExpect(status().isNotFound)
        }

        @Test
        fun `화면에서 보지 못한 사람이 그사이 들어왔으면 409, 그사이 나간 사람은 빼고 친구가 된다`() {
            val room = openRoom()
            join(room, sua)
            val seen = get(room, host).json()
            join(room, yujin)

            complete(room, seen).andExpect(status().isConflict)
            assertThat(friends(host)).isEmpty()

            val seenAgain = get(room, host).json()
            remove(room, seenAgain["members"].single { it["name"].textValue() == "윤수아" }["id"].longValue(), sua)
            complete(room, seenAgain).andExpect(status().isOk)
            assertThat(friends(host).map { it["name"].textValue() }).containsExactly("최유진")
            assertThat(friends(sua)).isEmpty()
        }

        @Test
        fun `연 사람만 끝낼 수 있고, 혼자서는 끝낼 수 없다`() {
            val room = openRoom()
            complete(room).andExpect(status().isConflict)
            join(room, sua)

            call(POST, "$ROOMS/${room["id"]}/complete", sua, mapOf("memberIds" to room.memberIds())).andExpect(status().isNotFound)
        }

        @Test
        fun `서로 차단한 두 사람만 빼고 이어지고, 이어진 사람끼리의 요청은 사라진다`() {
            block(sua, yujin)
            val link = call(POST, "/api/v1/friend-links", host, mapOf("kind" to "MANY")).json()["url"].textValue().substringAfterLast('/')
            call(POST, "/api/v1/friend-links/open/$link/accept", sua).andExpect(status().isOk)
            val room = openRoom()
            listOf(sua, yujin).forEach { join(room, it) }

            complete(room).andExpect(status().isOk)

            assertThat(friends(host)).hasSize(2)
            assertThat(friends(sua).map { it["name"].textValue() }).containsExactly("하윤지")
            assertThat(friends(yujin).map { it["name"].textValue() }).containsExactly("하윤지")
            assertThat(call(GET, "/api/v1/friend-requests", host).json()["received"]).isEmpty()
        }
    }

    @Nested
    @DisplayName("모임의 시작일과 더 부르기")
    inner class Gatherings {

        @Test
        fun `시작일은 같은 모임의 친구에게만 보인다`() {
            val outsider = createNamed("친구지만모임밖")
            createFriendship(sua, outsider)
            val room = openRoom()
            listOf(sua, yujin).forEach { join(room, it) }
            complete(room)

            startDate(sua, LocalDate.of(2027, 3, 2)).andExpect(status().isNoContent)
            startDate(yujin, LocalDate.of(2027, 1, 4)).andExpect(status().isNoContent)

            val seen = groups(host).single()["startDates"]
            val names = friends(host).associate { it["id"].longValue() to it["name"].textValue() }
            assertThat(seen.map { names[it["friendId"].longValue()] to it["startOn"].textValue() })
                .containsExactly("최유진" to "2027-01-04", "윤수아" to "2027-03-02")
            assertThat(groups(sua).single()["startOn"].textValue()).isEqualTo("2027-03-02")
            assertThat(groups(outsider)).isEmpty()

            startDate(sua, null)
            call(DELETE, "/api/v1/friends/${friends(yujin).single { it["name"].textValue() == "하윤지" }["id"]}", yujin)
            assertThat(groups(host).single()["startDates"]).isEmpty()
        }

        @Test
        fun `더 부른 사람은 같은 모임으로 이어지고, 원래 있던 사람과 저절로 친구가 되지는 않는다`() {
            val first = openRoom()
            join(first, sua)
            complete(first)
            val groupId = groups(host).single()["id"]

            val second = call(POST, ROOMS, host, mapOf("name" to "입사 동기", "groupId" to groupId)).andExpect(status().isCreated).json()
            join(second, yujin)
            complete(second)

            val group = groups(host).single()
            assertThat(group["id"]).isEqualTo(groupId)
            assertThat(group["friendIds"]).hasSize(2)
            assertThat(friends(sua).map { it["name"].textValue() }).containsExactly("하윤지")
            startDate(yujin, LocalDate.of(2027, 1, 4))
            assertThat(groups(host).single()["startDates"]).hasSize(1)
            assertThat(groups(sua).single()["startDates"]).isEmpty()
        }

        @Test
        fun `혼자 만든 그룹에서는 시작일을 정할 수 없고, 남의 그룹으로는 부를 수 없다`() {
            val group = call(POST, "/api/v1/friend-groups", sua, mapOf("name" to "동기", "friendIds" to emptyList<Long>())).json()
            assertThat(group["gathering"].booleanValue()).isFalse()

            startDate(sua, LocalDate.of(2027, 3, 2)).andExpect(status().isConflict)
            call(POST, ROOMS, host, mapOf("name" to "입사 동기", "groupId" to group["id"])).andExpect(status().isNotFound)
        }

        private fun startDate(userId: Long, startOn: LocalDate?): ResultActions =
            call(PUT, "/api/v1/friend-groups/${groups(userId).single()["id"]}/start-date", userId, mapOf("startOn" to startOn))
    }

    @Test
    fun `지난 방은 다음 날 지운다`() {
        val room = openRoom()
        friendCleanupService.deleteExpired()
        get(room, host).andExpect(status().isOk)

        friendCleanupService.deleteExpired(LocalDateTime.now().plusDays(2))
        get(room, host).andExpect(status().isNotFound)
    }

    private fun createNamed(name: String): Long =
        createUser().also { call(PUT, "/api/v1/my-profile", it, mapOf("name" to name)).andExpect(status().isOk) }

    private fun openRoom(name: String = "입사 동기"): JsonNode =
        call(POST, ROOMS, host, mapOf("name" to name)).andExpect(status().isCreated).json()

    private fun find(code: String, userId: Long): ResultActions = call(POST, "$ROOMS/find", userId, mapOf("code" to code))

    private fun join(room: JsonNode, userId: Long): ResultActions = call(POST, "$ROOMS/open/${room.token()}/join", userId)

    private fun get(room: JsonNode, userId: Long): ResultActions = call(GET, "$ROOMS/${room["id"]}", userId)

    private fun remove(room: JsonNode, memberId: Long, userId: Long) =
        call(DELETE, "$ROOMS/${room["id"]}/members/$memberId", userId).andExpect(status().isNoContent)

    /** 연 사람이 [seen] 을 보고 누른다 */
    private fun complete(room: JsonNode, seen: JsonNode = get(room, host).json()): ResultActions =
        call(POST, "$ROOMS/${room["id"]}/complete", host, mapOf("memberIds" to seen.memberIds()))

    private fun block(userId: Long, otherId: Long) {
        val (friendId, _) = createFriendship(userId, otherId)
        call(POST, "/api/v1/user-blocks", userId, mapOf("friendId" to friendId)).andExpect(status().isNoContent)
    }

    private fun friends(userId: Long): JsonNode = call(GET, "/api/v1/friends", userId).json()

    private fun groups(userId: Long): JsonNode = call(GET, "/api/v1/friend-groups", userId).json()

    private fun ResultActions.names(): List<String> = json()["members"].map { it["name"].textValue() }

    private fun ResultActions.memberId(name: String): Long = json()["members"].single { it["name"].textValue() == name }["id"].longValue()

    private fun JsonNode.memberIds(): List<Long> = this["members"].map { it["id"].longValue() }

    private fun JsonNode.token(): String = this["url"].textValue().substringAfterLast('/')

    private fun expire(room: JsonNode) = transactionTemplate.executeWithoutResult {
        entityManager.createNativeQuery("UPDATE friend_rooms SET expires_at = :now WHERE id = :id")
            .setParameter("now", LocalDateTime.now().minusSeconds(1)).setParameter("id", room["id"].longValue()).executeUpdate()
    }

    companion object {
        private const val ROOMS = "/api/v1/friend-rooms"
    }
}
