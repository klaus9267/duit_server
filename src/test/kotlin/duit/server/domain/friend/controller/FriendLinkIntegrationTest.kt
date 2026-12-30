package duit.server.domain.friend.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.friend.entity.FriendLinkKind
import duit.server.domain.friend.service.FriendCleanupService
import duit.server.domain.friend.service.FriendLinkService
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("/api/v1/friend-links - 친구 링크와 QR")
class FriendLinkIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var friendCleanupService: FriendCleanupService

    private var me: Long = 0
    private var sua: Long = 0
    private val today = LocalDate.now()

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        sua = createUser("수아")
        call(PUT, "/api/v1/my-profile", me, mapOf("name" to "강채린"))
    }

    @Test
    fun `QR 을 찍으면 바로 친구가 되고, 다시 찍어도 같은 친구 번호를 준다`() {
        val token = createLink("QR").token()

        val friendId = accept(token, sua).andExpect(status().isOk).json()["friendId"].longValue()

        assertThat(accept(token, sua).json()["friendId"].longValue()).isEqualTo(friendId)
        assertThat(friends(sua).single()["id"].longValue()).isEqualTo(friendId)
        assertThat(friends(me)).hasSize(1)
        // 화면에 띄운 QR 은 여러 사람이 찍을 수 있다
        assertThat(accept(token, createUser()).json()["friendId"].isNull).isFalse()
    }

    @Test
    fun `QR 은 화면을 다시 열어도 같은 것을 주고, 시간이 얼마 남지 않으면 새로 만든다`() {
        val first = createLink("QR")
        assertThat(createLink("QR")).isEqualTo(first)
        assertThat(links()).isEmpty()

        age(first.token(), Duration.ofMinutes(6))

        assertThat(createLink("QR").token()).isNotEqualTo(first.token())
    }

    @Test
    fun `지나간 QR 로 들어오면 주인이 확인해야 친구가 되고, 하루가 지나면 열리지 않는다`() {
        val token = createLink("QR").token()
        age(token, Duration.ofMinutes(11))

        assertThat(open(token, null).json()["instant"].booleanValue()).isFalse()
        assertThat(accept(token, sua).andExpect(status().isOk).json()["friendId"].isNull).isTrue()
        assertThat(friends(me)).isEmpty()
        assertThat(received(me)).hasSize(1)

        age(token, Duration.ofDays(1))
        open(token, null).andExpect(status().isNotFound)
        accept(token, createUser()).andExpect(status().isNotFound)
    }

    @Test
    fun `한 사람에게 보내는 링크는 한 사람이 친구가 되면 닫힌다`() {
        val token = createLink("ONE").token()
        assertThat(links()).hasSize(1)

        val friendId = accept(token, sua).json()["friendId"].longValue()

        assertThat(links()).isEmpty()
        accept(token, createUser()).andExpect(status().isNotFound)
        open(token, null).andExpect(status().isNotFound)
        // 친구가 된 사람이 응답을 받지 못해 다시 누른 것은 받아 준다
        assertThat(accept(token, sua).andExpect(status().isOk).json()["friendId"].longValue()).isEqualTo(friendId)
    }

    @Test
    fun `여러 명에게 보내는 링크는 누른 사람을 주인이 한 명씩 확인한다`() {
        val token = createLink("MANY").token()
        val yujin = createUser("유진")

        listOf(sua, yujin, sua).forEach { assertThat(accept(token, it).andExpect(status().isOk).json()["friendId"].isNull).isTrue() }

        val requests = received(me)
        assertThat(requests).hasSize(2)
        call(POST, "/api/v1/friend-requests/${requests.last()["id"]}/accept", me).andExpect(status().isOk)
        assertThat(friends(me)).hasSize(1)
        assertThat(friends(sua)).hasSize(1)
        assertThat(friends(yujin)).isEmpty()
    }

    @Test
    fun `로그인하지 않아도 누가 보냈는지와 앞으로 7일의 근무가 보인다`() {
        createDuties(me, today.minusDays(1) to "E", today to "D", today.plusDays(6) to "sk", today.plusDays(7) to "D")
        val token = createLink("ONE").token()

        val preview = open(token, null).andExpect(status().isOk).json()

        assertThat(preview["ownerName"].textValue()).isEqualTo("강채린")
        assertThat(preview["instant"].booleanValue()).isTrue()
        assertThat(preview["mine"].booleanValue()).isFalse()
        assertThat(preview["duties"].map { it["kind"].textValue() to it["dates"].map(JsonNode::textValue) })
            .containsExactly("DAY" to listOf("$today"), "LEAVE" to listOf("${today.plusDays(6)}"))
        assertThat(preview["duties"].last()["name"].isNull).isTrue()
        assertThat(open(token, me).json()["mine"].booleanValue()).isTrue()
    }

    @Test
    fun `QR 에는 근무가 딸려 나가지 않는다`() {
        createDuties(me, today to "D")

        assertThat(open(createLink("QR").token(), sua).json()["duties"]).isEmpty()
    }

    @Test
    fun `주인만 링크를 닫을 수 있고, 닫은 링크는 열리지 않는다`() {
        val link = createLink("MANY")

        call(DELETE, "$LINKS/${link["id"]}", sua).andExpect(status().isNoContent)
        open(link.token(), sua).andExpect(status().isOk)

        repeat(2) { call(DELETE, "$LINKS/${link["id"]}", me).andExpect(status().isNoContent) }
        open(link.token(), sua).andExpect(status().isNotFound)
        accept(link.token(), sua).andExpect(status().isNotFound)
        assertThat(links()).isEmpty()
    }

    @Test
    fun `내가 만든 링크를 누르면 400, 없는 링크는 404, 로그인하지 않고 누르면 401`() {
        val token = createLink("ONE").token()

        accept(token, me).andExpect(status().isBadRequest)
        accept("no-such-token", sua).andExpect(status().isNotFound)
        call(POST, "$LINKS/open/$token/accept", null).andExpect(status().isUnauthorized)
    }

    @ParameterizedTest
    @EnumSource(FriendLinkKind::class, names = ["QR", "ONE", "MANY"])
    fun `나를 차단한 사람의 링크는 없는 링크와 똑같이 보이고, 내가 차단한 사람의 링크는 차단을 풀라고 한다`(kind: FriendLinkKind) {
        val (friendId, _) = createFriendship(me, sua)
        call(POST, "/api/v1/user-blocks", me, mapOf("friendId" to friendId)).andExpect(status().isNoContent)
        val mine = createLink(kind.name).token()
        val theirs = createLink(kind.name, sua).token()

        assertThat(accept(mine, sua).andExpect(status().isNotFound).json()["message"])
            .isEqualTo(accept("no-such-token", sua).json()["message"])
        open(mine, sua).andExpect(status().isNotFound)
        accept(theirs, me).andExpect(status().isConflict)
    }

    @Test
    fun `쉬는 날 링크에는 내일부터 2주 안의 쉬는 날과 비는 시각만 보인다`() {
        createDuties(
            me, today to "O", today.plusDays(1) to "N", today.plusDays(2) to "O", today.plusDays(3) to "sk",
            today.plusDays(4) to "hf", today.plusDays(5) to "D", today.plusDays(14) to "V", today.plusDays(15) to "O",
        )
        val link = createLink("DAYS_OFF_MANY")
        assertThat(link["url"].textValue()).contains("/o/")

        val opened = openDaysOff(link.token(), "first-browser-0001").andExpect(status().isOk).json()

        assertThat(opened["ownerName"].textValue()).isEqualTo("강채린")
        assertThat(opened["daysOff"].map { listOf(it["date"].asText(), it["freeFromMinute"].asText(), it["partial"].asText()) })
            .containsExactly(
                listOf("${today.plusDays(2)}", "840", "false"),
                listOf("${today.plusDays(3)}", "null", "false"),
                listOf("${today.plusDays(4)}", "null", "true"),
                listOf("${today.plusDays(14)}", "null", "false"),
            )
        // 휴가인지, 무슨 휴가인지는 어디에도 없다
        assertThat(opened["daysOff"].first().fieldNames().asSequence().toList()).containsExactly("date", "freeFromMinute", "partial")
    }

    @Test
    fun `한 사람에게 보낸 쉬는 날은 처음 연 브라우저에서만 다시 열린다`() {
        val token = createLink("DAYS_OFF_ONE").token()
        // 메신저가 링크를 미리 읽어도 닫히지 않는다
        assertThat(open(token, null).andExpect(status().isOk).json()["duties"]).isEmpty()

        repeat(2) { openDaysOff(token, "first-browser-0001").andExpect(status().isOk) }
        openDaysOff(token, "second-browser-001").andExpect(status().isNotFound)
        assertThat(links()).hasSize(1)

        val many = createLink("DAYS_OFF_MANY").token()
        listOf("first-browser-0001", "second-browser-001").forEach { openDaysOff(many, it).andExpect(status().isOk) }
    }

    @Test
    fun `쉬는 날 링크로는 친구가 되지 않고, 친구 링크로는 쉬는 날을 볼 수 없다`() {
        accept(createLink("DAYS_OFF_MANY").token(), sua).andExpect(status().isNotFound)
        openDaysOff(createLink("ONE").token(), "first-browser-0001").andExpect(status().isNotFound)
        assertThat(friends(me)).isEmpty()
    }

    @Test
    fun `지났거나 닫은 쉬는 날 링크는 열리지 않고, 브라우저를 밝히지 않으면 400`() {
        val old = createLink("DAYS_OFF_ONE").token().also { age(it, Duration.ofDays(7)) }
        val closed = createLink("DAYS_OFF_ONE")
        call(DELETE, "$LINKS/${closed["id"]}", me)

        listOf(old, closed.token()).forEach { openDaysOff(it, "first-browser-0001").andExpect(status().isNotFound) }
        openDaysOff(createLink("DAYS_OFF_ONE").token(), "").andExpect(status().isBadRequest)
    }

    @Test
    fun `보내는 링크는 50개까지 열어 둘 수 있다`() {
        val links = List(FriendLinkService.MAX_OPEN_LINKS) { createLink("ONE") }

        call(POST, LINKS, me, mapOf("kind" to "MANY")).andExpect(status().isConflict)

        call(DELETE, "$LINKS/${links.first()["id"]}", me)
        createLink("MANY")
    }

    @Test
    fun `지난 링크와 요청은 지우고 아직 열린 것은 남긴다`() {
        val old = createLink("ONE").token()
        val open = createLink("ONE").token()
        accept(createLink("MANY").token(), sua)
        age(old, Duration.ofDays(8))

        friendCleanupService.deleteExpired()
        assertThat(links().map { it.token() }).contains(open)
        assertThat(received(me)).hasSize(1)

        friendCleanupService.deleteExpired(LocalDateTime.now().plusDays(31))
        assertThat(links()).isEmpty()
        assertThat(received(me)).isEmpty()
    }

    private fun createLink(kind: String, userId: Long = me): JsonNode =
        call(POST, LINKS, userId, mapOf("kind" to kind)).andExpect(status().isCreated).json()

    private fun links(): JsonNode = call(GET, LINKS, me).andExpect(status().isOk).json()

    private fun open(token: String, userId: Long?): ResultActions = call(GET, "$LINKS/open/$token", userId)

    private fun accept(token: String, userId: Long): ResultActions = call(POST, "$LINKS/open/$token/accept", userId)

    private fun openDaysOff(token: String, viewer: String): ResultActions =
        call(POST, "$LINKS/open/$token/days-off", null, mapOf("viewer" to viewer))

    private fun friends(userId: Long): JsonNode = call(GET, "/api/v1/friends", userId).json()

    private fun received(userId: Long): JsonNode = call(GET, "/api/v1/friend-requests", userId).json()["received"]

    private fun JsonNode.token(): String = this["url"].textValue().substringAfterLast('/')

    /** 링크를 [ago] 만큼 전에 만든 것으로 바꾼다 */
    private fun age(token: String, ago: Duration) = transactionTemplate.executeWithoutResult {
        val (createdAt, expiresAt) = entityManager
            .createQuery("SELECT l.createdAt, l.expiresAt FROM FriendLink l WHERE l.token = :token", Array<Any>::class.java)
            .setParameter("token", token).singleResult.map { it as LocalDateTime }
        entityManager.createNativeQuery("UPDATE friend_links SET created_at = :createdAt, expires_at = :expiresAt WHERE token = :token")
            .setParameter("createdAt", createdAt - ago).setParameter("expiresAt", expiresAt - ago).setParameter("token", token)
            .executeUpdate()
    }

    companion object {
        private const val LINKS = "/api/v1/friend-links"
    }
}
