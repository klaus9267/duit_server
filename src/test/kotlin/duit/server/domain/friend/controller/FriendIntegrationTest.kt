package duit.server.domain.friend.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PATCH
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("/api/v1/friends - 친구와 그룹")
class FriendIntegrationTest : CommittedIntegrationTestSupport() {

    private var me: Long = 0
    private var sua: Long = 0
    private val today = LocalDate.now()

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        sua = createUser("수아")
    }

    @Nested
    @DisplayName("목록과 보여 주는 것")
    inner class Sharing {

        @Test
        fun `친구 이름과 서로 보여 주는 것을 준다`() {
            call(PUT, "/api/v1/my-profile", sua, mapOf("name" to "윤수아"))
            val (friendId, _) = createFriendship(me, sua, createdAt = LocalDateTime.of(2026, 11, 20, 9, 0))

            val friend = friends(me).single()

            assertThat(friend["id"].longValue()).isEqualTo(friendId)
            assertThat(friend["name"].textValue()).isEqualTo("윤수아")
            assertThat(friend["shares"]).isEqualTo(friend["sharesWithMe"]).isEqualTo(shares(sleep = false, status = false))
            assertThat(friend["visibleFrom"].textValue()).isEqualTo("2026-11-01")
            assertThat(friend["status"].isNull).isTrue()
        }

        @Test
        fun `보낸 칸만 바뀌고, 상대는 바뀐 만큼만 본다`() {
            val (friendId, myIdForSua) = createFriendship(me, sua)
            createDuties(me, today to "D", today.plusDays(1) to "sk")

            call(PATCH, FRIENDS, me, mapOf("friendIds" to listOf(friendId), "favorite" to true, "shares" to mapOf("daysOff" to false, "status" to true)))
                .andExpect(status().isNoContent)

            val mine = friends(me).single()
            assertThat(mine["favorite"].booleanValue()).isTrue()
            assertThat(mine["shares"]).isEqualTo(shares(daysOff = false, sleep = false, status = true))
            assertThat(mine["sharesWithMe"]).isEqualTo(shares(sleep = false, status = false))

            val seen = friends(sua).single()
            assertThat(seen["favorite"].booleanValue()).isFalse()
            assertThat(seen["sharesWithMe"]).isEqualTo(mine["shares"])
            assertThat(seen["status"].textValue()).isIn("BEFORE_WORK", "WORKING", "AFTER_WORK")
            assertThat(duties(sua, today, today.plusDays(1)).getValue(myIdForSua).map { it["kind"].textValue() }).containsExactly("DAY")
        }

        @Test
        fun `남의 친구 번호는 바꾸지 못한다`() {
            val (_, notMine) = createFriendship(me, sua)

            call(PATCH, FRIENDS, me, mapOf("friendIds" to listOf(notMine), "favorite" to true)).andExpect(status().isNoContent)

            assertThat(friends(sua).single()["favorite"].booleanValue()).isFalse()
        }

        private fun shares(duty: Boolean = true, daysOff: Boolean = true, sleep: Boolean, status: Boolean): JsonNode =
            objectMapper.valueToTree(mapOf("duty" to duty, "daysOff" to daysOff, "sleep" to sleep, "status" to status))
    }

    @Nested
    @DisplayName("친구들의 근무")
    inner class Duties {

        @Test
        fun `친구가 된 달부터 보이고, 휴가의 이름은 보이지 않는다`() {
            val since = LocalDateTime.of(2026, 12, 20, 9, 0)
            val (friendId, _) = createFriendship(me, sua, createdAt = since)
            createDuties(
                sua,
                LocalDate.of(2026, 11, 30) to "D", LocalDate.of(2026, 12, 1) to "E",
                LocalDate.of(2026, 12, 2) to "sk", LocalDate.of(2026, 12, 3) to "E",
            )

            val response = call(GET, "$FRIENDS/duties?from=2026-11-01&to=2026-12-31", me).andExpect(status().isOk)
            val duties = response.json().single { it["friendId"].longValue() == friendId }["duties"]

            assertThat(duties.map { it["name"].textValue() to it["dates"].map(JsonNode::textValue) }).containsExactly(
                "이브닝" to listOf("2026-12-01", "2026-12-03"),
                null to listOf("2026-12-02"),
            )
            assertThat(response.andReturn().response.getContentAsString(Charsets.UTF_8)).doesNotContain("병")
        }

        @Test
        fun `고른 친구만 볼 수 있고, 친구가 아닌 사람은 나오지 않는다`() {
            val yujin = createUser("유진")
            val stranger = createUser("모르는사람")
            val (suaId, _) = createFriendship(me, sua)
            createFriendship(me, yujin)
            val (notMine, _) = createFriendship(sua, stranger)

            assertThat(duties(me, today, today)).hasSize(2)
            assertThat(duties(me, today, today, "&friendIds=$suaId,$notMine").keys).containsExactly(suaId)
        }

        @ParameterizedTest(name = "{0} ~ {1} → {2}")
        @CsvSource("2026-01-01, 2027-01-01, 200", "2026-01-01, 2027-01-02, 400", "2026-12-02, 2026-12-01, 400", "2026-12, 2026-12-31, 400")
        fun `한 해까지 볼 수 있다`(from: String, to: String, expected: Int) {
            call(GET, "$FRIENDS/duties?from=$from&to=$to", me).andExpect(status().`is`(expected))
        }
    }

    @Nested
    @DisplayName("끊기")
    inner class Disconnect {

        @Test
        fun `서로의 목록과 그룹에서 사라진다`() {
            val (friendId, myIdForSua) = createFriendship(me, sua)
            createGroup(me, "동기", friendId)
            createGroup(sua, "같이 노는 사람", myIdForSua)

            repeat(2) { call(DELETE, "$FRIENDS/$friendId", me).andExpect(status().isNoContent) }

            assertThat(friends(me)).isEmpty()
            assertThat(friends(sua)).isEmpty()
            assertThat(groups(me).single()["friendIds"]).isEmpty()
            assertThat(groups(sua).single()["friendIds"]).isEmpty()
        }

        @Test
        fun `남의 친구 번호로는 끊지 못한다`() {
            val (_, notMine) = createFriendship(me, sua)

            call(DELETE, "$FRIENDS/$notMine", me).andExpect(status().isNoContent)

            assertThat(friends(me)).hasSize(1)
        }
    }

    @Nested
    @DisplayName("그룹")
    inner class Groups {

        @Test
        fun `한 친구를 여러 그룹에 넣고, 이름과 친구를 바꾸고, 지운다`() {
            val yujin = createUser("유진")
            val (suaId, notMine) = createFriendship(me, sua)
            val (yujinId, _) = createFriendship(me, yujin)

            val peers = createGroup(me, " 입사  동기 ", suaId, yujinId, notMine)
            val ward = createGroup(me, "72병동", suaId)
            assertThat(peers["name"].textValue()).isEqualTo("입사 동기")
            assertThat(peers["friendIds"].map(JsonNode::longValue)).containsExactly(suaId, yujinId)

            val changed = call(PUT, "$GROUPS/${peers["id"]}", me, group("동기", yujinId)).andExpect(status().isOk).json()
            assertThat(groups(me)).containsExactly(changed, ward)
            assertThat(changed["friendIds"].map(JsonNode::longValue)).containsExactly(yujinId)

            repeat(2) { call(DELETE, "$GROUPS/${ward["id"]}", me).andExpect(status().isNoContent) }
            assertThat(groups(me)).containsExactly(changed)
            assertThat(friends(me)).hasSize(2)
        }

        @Test
        fun `남의 그룹은 보이지도 바뀌지도 않는다`() {
            val mine = createGroup(me, "동기")

            assertThat(groups(sua)).isEmpty()
            call(PUT, "$GROUPS/${mine["id"]}", sua, group("내 것")).andExpect(status().isNotFound)
            call(DELETE, "$GROUPS/${mine["id"]}", sua).andExpect(status().isNoContent)
            assertThat(groups(me)).containsExactly(mine)
        }

        @Test
        fun `이름이 비었으면 400`() {
            call(POST, GROUPS, me, group("\u3164")).andExpect(status().isBadRequest)
        }
    }

    private fun friends(userId: Long): JsonNode = call(GET, FRIENDS, userId).andExpect(status().isOk).json()

    private fun duties(userId: Long, from: LocalDate, to: LocalDate, query: String = ""): Map<Long, JsonNode> =
        call(GET, "$FRIENDS/duties?from=$from&to=$to$query", userId).andExpect(status().isOk).json()
            .associate { it["friendId"].longValue() to it["duties"] }

    private fun groups(userId: Long): JsonNode = call(GET, GROUPS, userId).andExpect(status().isOk).json()

    private fun createGroup(userId: Long, name: String, vararg friendIds: Long): JsonNode =
        call(POST, GROUPS, userId, group(name, *friendIds)).andExpect(status().isCreated).json()

    private fun group(name: String, vararg friendIds: Long) = mapOf("name" to name, "friendIds" to friendIds.toList())

    companion object {
        private const val FRIENDS = "/api/v1/friends"
        private const val GROUPS = "/api/v1/friend-groups"
    }
}
