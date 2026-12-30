package duit.server.domain.friend.service

import com.fasterxml.jackson.databind.JsonNode
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PATCH
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("친구 (MySQL) — 겹친 요청")
class FriendMySqlTest : MySqlIntegrationTestSupport() {

    @Test
    fun `한 사람용 링크를 여러 명이 한꺼번에 눌러도 한 사람만 친구가 된다`() {
        repeat(3) {
            val me = createUser()
            val others = List(6) { createUser() }
            val token = link(me, "ONE")

            val statuses = concurrently(others.size) { statusOf(POST, "/api/v1/friend-links/open/$token/accept", others[it]) }.map { it.getOrThrow() }

            assertThat(statuses.sorted()).isEqualTo(listOf(200) + List(5) { 404 })
            assertThat(friends(me)).hasSize(1)
            assertThat(others.sumOf { friends(it).size() }).isEqualTo(1)
        }
    }

    @Test
    fun `서로의 QR 을 한꺼번에 여러 번 찍어도 한 쌍만 생긴다`() {
        repeat(3) {
            val people = List(2) { createUser() }
            val tokens = people.map { link(it, "QR") }

            val friendIds = concurrently(8) { index ->
                val (mine, theirs) = if (index % 2 == 0) 0 to 1 else 1 to 0
                mine to call(POST, "/api/v1/friend-links/open/${tokens[theirs]}/accept", people[mine])
                    .andExpect(status().isOk).json()["friendId"].longValue()
            }.map { it.getOrThrow() }

            assertThat(friendIds.toSet()).hasSize(2)
            people.forEach { assertThat(friends(it)).hasSize(1) }
        }
    }

    @Test
    fun `서로 요청하는 때가 겹치면 요청이 엇갈려 남지 않고 친구가 된다`() {
        repeat(3) {
            val people = List(2) { createUser() }
            val tokens = people.map { link(it, "MANY") }

            concurrently(4) { statusOf(POST, "/api/v1/friend-links/open/${tokens[1 - it % 2]}/accept", people[it % 2]) }
                .forEach { assertThat(it.getOrThrow()).isEqualTo(200) }

            people.forEach {
                assertThat(friends(it)).hasSize(1)
                assertThat(call(GET, "/api/v1/friend-requests", it).json()).allSatisfy { requests -> assertThat(requests).isEmpty() }
            }
        }
    }

    @Test
    fun `차단과 친구 하기가 겹쳐도 차단한 사람이 친구로 남지 않는다`() {
        repeat(3) {
            val me = createUser()
            val other = createUser()
            val token = link(me, "QR")
            val (friendId, _) = createFriendship(me, other)

            concurrently(6) {
                when (it % 3) {
                    0 -> statusOf(POST, "/api/v1/user-blocks", me, mapOf("friendId" to friendId))
                    1 -> statusOf(POST, "/api/v1/friend-links/open/$token/accept", other)
                    else -> statusOf(DELETE, "/api/v1/friends/$friendId", me)
                }
            }.forEach { assertThat(it.getOrThrow()).isIn(200, 204, 404) }

            if (call(GET, "/api/v1/user-blocks", me).json().size() > 0) {
                assertThat(friends(me)).isEmpty()
                assertThat(friends(other)).isEmpty()
            }
            assertThat(friends(me).size()).isEqualTo(friends(other).size())
        }
    }

    @Test
    fun `모르는 사람들이 한꺼번에 친구가 되고 끊고 요청해도 서로 막지 않는다`() {
        val owners = List(4) { createUser() }
        val tokens = owners.map { link(it, "QR") to link(it, "MANY") }
        val visitors = List(12) { createUser() }

        concurrently(visitors.size) { index ->
            val (qr, many) = tokens[index % tokens.size]
            val visitor = visitors[index]
            statusOf(POST, "/api/v1/friend-links/open/$many/accept", visitor).also { assertThat(it).isEqualTo(200) }
            val friendId = call(POST, "/api/v1/friend-links/open/$qr/accept", visitor).andExpect(status().isOk).json()["friendId"]
            statusOf(DELETE, "/api/v1/friends/$friendId", visitor)
        }.forEach { assertThat(it.getOrThrow()).isEqualTo(204) }

        assertThat(owners).allSatisfy { assertThat(friends(it)).isEmpty() }
    }

    @Test
    fun `탈퇴와 친구 하기가 겹쳐도 둘 다 끝난다`() {
        repeat(3) {
            val me = createUser()
            val others = List(4) { createUser() }
            val token = link(me, "QR")

            concurrently(others.size + 1) { index ->
                if (index == 0) statusOf(DELETE, "/api/v1/users", me)
                else statusOf(POST, "/api/v1/friend-links/open/$token/accept", others[index - 1])
            }.forEach { assertThat(it.getOrThrow()).isIn(200, 204, 404) }

            others.forEach { assertThat(friends(it)).isEmpty() }
        }
    }

    @Test
    fun `같은 그룹을 한꺼번에 고쳐도 마지막에 고친 그대로 남고, 남의 그룹을 막지 않는다`() {
        val me = createUser()
        val friendIds = List(6) { createFriendship(me, createUser()).first }
        val groupId = call(POST, "/api/v1/friend-groups", me, group(emptyList())).json()["id"].longValue()

        concurrently(6) { index ->
            val owner = if (index < 3) me else createUser()
            val id = if (index < 3) groupId else call(POST, "/api/v1/friend-groups", owner, group(emptyList())).json()["id"].longValue()
            statusOf(PUT, "/api/v1/friend-groups/$id", owner, group(friendIds.drop(index)))
        }.forEach { assertThat(it.getOrThrow()).isEqualTo(200) }

        val saved = call(GET, "/api/v1/friend-groups", me).json().single()["friendIds"].map(JsonNode::longValue)
        assertThat(saved).isIn(friendIds, friendIds.drop(1), friendIds.drop(2))
    }

    @Test
    fun `여러 방이 한꺼번에 끝나도 서로 막지 않고 모두 이어진다`() {
        val rooms = List(4) { mutableListOf<Long>() }
        // 회원 번호가 방끼리 엇갈리게 만든다
        repeat(5) { rooms.forEach { it += createUser() } }
        val opened = rooms.map { people ->
            openRoom(people.first()).also { room -> people.drop(1).forEach { join(room, it) } }
        }

        concurrently(rooms.size) { complete(opened[it], rooms[it].first()) }.forEach { assertThat(it.getOrThrow()).isEqualTo(200) }

        assertThat(rooms.flatten()).allSatisfy { person ->
            assertThat(friends(person)).hasSize(4)
            assertThat(call(GET, "/api/v1/friend-groups", person).json().single()["friendIds"]).hasSize(4)
        }
    }

    @Test
    fun `들어오는 사람과 친구 되기가 겹쳐도 들어온 사람만 남겨지지 않는다`() {
        repeat(3) {
            val host = createUser()
            val room = openRoom(host)
            join(room, createUser())
            val late = List(3) { createUser() }

            val statuses = concurrently(4) { index ->
                if (index == 0) complete(room, host) else statusOf(POST, "/api/v1/friend-rooms/open/${room.token()}/join", late[index - 1])
            }.map { it.getOrThrow() }

            // 먼저 들어온 사람이 있으면 연 사람이 다시 보게 하고, 먼저 끝났으면 늦은 사람은 들어오지 못한다
            val joined = statuses.drop(1).count { it == 200 }
            if (statuses.first() == 200) assertThat(joined).isZero() else assertThat(statuses.first()).isEqualTo(409)
            assertThat(friends(host).size()).isEqualTo(if (statuses.first() == 200) 1 else 0)
        }
    }

    @Test
    fun `가까이 있는 두 사람이 동시에 눌러도 친구가 된다`() {
        repeat(3) {
            val people = List(2) { createUser() }
            // 폰과 태블릿에서 함께 켜도 번호는 하나다
            val codes = people.map { person ->
                concurrently(3) { call(POST, "/api/v1/nearby", person, mapOf("codes" to emptyList<String>())).andExpect(status().isOk).json()["code"].textValue() }
                    .map { it.getOrThrow() }.toSet().single()
            }

            concurrently(2) { statusOf(POST, "/api/v1/nearby/${codes[1 - it]}/press", people[it]) }
                .forEach { assertThat(it.getOrThrow()).isEqualTo(200) }

            people.forEach { assertThat(friends(it)).hasSize(1) }
        }
    }

    @Test
    fun `한 사람에게 보낸 쉬는 날 링크를 여러 브라우저가 한꺼번에 열어도 하나만 열린다`() {
        repeat(3) {
            val token = link(createUser(), "DAYS_OFF_ONE")
            val open = { index: Int -> statusOf(POST, "/api/v1/friend-links/open/$token/days-off", null, mapOf("viewer" to "browser-number-000$index")) }

            val statuses = concurrently(5, open).map { it.getOrThrow() }

            assertThat(statuses.sorted()).isEqualTo(listOf(200) + List(4) { 404 })
            assertThat(List(5, open)).isEqualTo(statuses)
        }
    }

    @Test
    fun `근무 링크나 캘린더 구독 주소를 한꺼번에 열어도 주소는 하나다`() {
        val options = mapOf(
            "duty-link" to mapOf("hidesPast" to true, "showsSleep" to false),
            "calendar-feed" to mapOf("content" to "DUTY", "nameStyle" to "NAME", "includesDaysOff" to true, "timed" to false),
        )
        options.forEach { (path, body) ->
            repeat(3) {
                val me = createUser()

                val urls = concurrently(5) {
                    call(PUT, "/api/v1/$path", me, body).andExpect(status().isOk).json()["url"].textValue()
                }.map { it.getOrThrow() }

                assertThat(urls.toSet()).describedAs(path).hasSize(1)
            }
        }
    }

    @Test
    fun `약속을 고치고 답하고 친구를 끊는 요청이 겹쳐도 서로 막지 않는다`() {
        val today = LocalDate.now()
        repeat(3) {
            val host = createUser()
            val guests = List(3) { createUser() }
            val friendIds = guests.map { createFriendship(host, it) }
            val plan = { count: Int -> mapOf("friendIds" to friendIds.take(count).map { it.first }, "settled" to true) }
            call(PUT, "/api/v1/meetups/$today", host, plan(3)).andExpect(status().isOk)
            val invitations = guests.map { call(GET, "/api/v1/meetups", it).json()["invited"].single()["id"].longValue() }

            concurrently(7) { index ->
                when (index) {
                    0, 1 -> statusOf(PUT, "/api/v1/meetups/$today", host, plan(index + 2))
                    2 -> statusOf(DELETE, "/api/v1/friends/${friendIds[2].second}", guests[2])
                    3 -> statusOf(PUT, "/api/v1/meetups/$today", guests[0], mapOf("friendIds" to listOf(friendIds[0].second), "settled" to false))
                    else -> statusOf(PUT, "/api/v1/meetups/invitations/${invitations[index - 4]}/answer", guests[index - 4], mapOf("answer" to "YES"))
                }
            }.forEach { assertThat(it.getOrThrow()).isIn(200, 204, 404) }

            val hosting = call(GET, "/api/v1/meetups", host).json()["hosting"].single()
            assertThat(hosting["guests"].map { it["answer"].asText() }).containsExactly("YES", "YES")
        }
    }

    @Test
    fun `약속을 물어보는 때와 불린 친구의 탈퇴가 겹쳐도 둘 다 끝난다`() {
        val date = LocalDate.now().plusDays(3)
        repeat(3) {
            val host = createUser()
            val guests = List(4) { createUser() }
            val plan = mapOf("friendIds" to guests.map { createFriendship(host, it).first }, "settled" to false)

            concurrently(guests.size) { index ->
                if (index == 0) statusOf(PUT, "/api/v1/meetups/$date", host, plan) else statusOf(DELETE, "/api/v1/users", guests[index])
            }.forEach { assertThat(it.getOrThrow()).isIn(200, 204) }

            assertThat(call(GET, "/api/v1/meetups", host).json()["hosting"].single()["guests"]).hasSize(1)
            assertThat(messagesTo(guests.first())).hasSize(1)
        }
    }

    @Test
    fun `주소나 번호에 한글을 넣어도 없는 것으로 답한다`() {
        val me = createUser()

        listOf("friend-links/open/없는링크", "friend-rooms/open/없는링크", "duty-link/open/없는링크", "calendar-feed/없는주소/duit.ics")
            .forEach { assertThat(statusOf(GET, "/api/v1/$it", me)).isEqualTo(404) }
        assertThat(statusOf(POST, "/api/v1/friend-links/open/없는링크/days-off", null, mapOf("viewer" to "browser-number-0001"))).isEqualTo(404)
        assertThat(statusOf(POST, "/api/v1/nearby/번호/press", me)).isIn(400, 404)
        assertThat(statusOf(POST, "/api/v1/friend-rooms/find", me, mapOf("code" to "번호번호"))).isIn(400, 404)
        assertThat(statusOf(POST, "/api/v1/nearby", me, mapOf("codes" to listOf("번호", "가나다라마바사아")))).isIn(200, 400)
    }

    @Test
    fun `보낸 칸만 바뀐다`() {
        val me = createUser()
        val friendIds = List(3) { createFriendship(me, createUser()).first }

        call(PATCH, "/api/v1/friends", me, mapOf("friendIds" to friendIds.take(2), "shares" to mapOf("sleep" to true, "duty" to false)))
            .andExpect(status().isNoContent)
        call(PATCH, "/api/v1/friends", me, mapOf("friendIds" to friendIds.take(1), "favorite" to true)).andExpect(status().isNoContent)

        val saved = friends(me).associate { it["id"].longValue() to (it["favorite"].booleanValue() to it["shares"].map(JsonNode::booleanValue)) }
        assertThat(saved.values).containsExactly(
            true to listOf(false, true, true, false),
            false to listOf(false, true, true, false),
            false to listOf(true, true, false, false),
        )
    }

    private fun openRoom(host: Long): JsonNode =
        call(POST, "/api/v1/friend-rooms", host, mapOf("name" to "입사 동기")).andExpect(status().isCreated).json()

    private fun join(room: JsonNode, userId: Long) =
        call(POST, "/api/v1/friend-rooms/open/${room.token()}/join", userId).andExpect(status().isOk)

    /** 연 사람이 지금 보이는 사람들과 친구가 된다 */
    private fun complete(room: JsonNode, host: Long): Int {
        val seen = call(GET, "/api/v1/friend-rooms/${room["id"]}", host).json()["members"].map { it["id"].longValue() }
        return statusOf(POST, "/api/v1/friend-rooms/${room["id"]}/complete", host, mapOf("memberIds" to seen))
    }

    private fun JsonNode.token(): String = this["url"].textValue().substringAfterLast('/')

    private fun group(friendIds: List<Long>) = mapOf("name" to "동기", "friendIds" to friendIds)

    private fun link(userId: Long, kind: String): String =
        call(POST, "/api/v1/friend-links", userId, mapOf("kind" to kind)).andExpect(status().isCreated)
            .json()["url"].textValue().substringAfterLast('/')

    private fun friends(userId: Long): JsonNode = call(GET, "/api/v1/friends", userId).andExpect(status().isOk).json()

    private fun statusOf(method: HttpMethod, path: String, userId: Long?, body: Any? = null): Int =
        call(method, path, userId, body).andReturn().response.status
}
