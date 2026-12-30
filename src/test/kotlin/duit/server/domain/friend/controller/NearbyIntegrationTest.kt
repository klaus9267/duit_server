package duit.server.domain.friend.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.friend.entity.NearbyPerson
import duit.server.domain.friend.service.FriendCleanupService
import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncDocumentId
import duit.server.domain.user.entity.User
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
import java.time.Duration
import java.time.LocalDateTime

@DisplayName("/api/v1/nearby - 가까이 있는 사람과 친구 되기")
class NearbyIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var friendCleanupService: FriendCleanupService

    private var me: Long = 0
    private var yujin: Long = 0

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        yujin = createUser("유진")
        call(PUT, "/api/v1/my-profile", yujin, mapOf("name" to "최유진"))
        transactionTemplate.executeWithoutResult {
            val user = entityManager.getReference(User::class.java, yujin)
            entityManager.persist(SyncDocument(SyncDocumentId(yujin, "dutySpaceSettings", "main"), user, body = """{"role":"NURSE"}"""))
        }
    }

    @Test
    fun `화면을 함께 켠 사람의 번호를 보내면 이름과 역할이 보인다`() {
        val code = look(yujin).code()

        val person = look(me, code)["people"].single()

        assertThat(person["code"].textValue()).isEqualTo(code)
        assertThat(person["name"].textValue()).isEqualTo("최유진")
        assertThat(person["role"].textValue()).isEqualTo("NURSE")
        assertThat(listOf("pressedByMe", "pressedMe").map { person[it].booleanValue() }).containsExactly(false, false)
        assertThat(person["friendId"].isNull).isTrue()
        // 번호를 받지 않았으면 가까이에 있어도 알 수 없고, 내 번호를 보내도 내가 나오지 않는다
        assertThat(look(me)["people"]).isEmpty()
        assertThat(look(me, look(me).code(), "AAAAAAAA")["people"]).isEmpty()
    }

    @Test
    fun `화면을 닫거나 소식이 끊기면 사라진다`() {
        val code = look(yujin).code()
        age(yujin, Duration.ofSeconds(21))
        assertThat(look(me, code)["people"]).isEmpty()

        look(yujin)
        assertThat(look(me, code)["people"]).hasSize(1)

        repeat(2) { call(DELETE, NEARBY, yujin).andExpect(status().isNoContent) }
        assertThat(look(me, code)["people"]).isEmpty()
        press(me, code).andExpect(status().isNotFound)
    }

    @Test
    fun `알리는 번호는 몇 분마다 바뀌고, 바로 앞의 번호도 같은 사람으로 이어진다`() {
        val first = look(yujin).code()
        val id = look(me, first)["people"].single()["id"]
        assertThat(look(yujin).code()).isEqualTo(first)

        age(yujin, Duration.ofMinutes(6))
        val second = look(yujin).code()

        assertThat(second).isNotEqualTo(first)
        listOf(first, second).forEach { code ->
            val person = look(me, code)["people"].single()
            assertThat(person["id"]).isEqualTo(id)
            assertThat(person["code"].textValue()).isEqualTo(code)
        }
        // 두 번호를 함께 보내도 한 사람이다
        assertThat(look(me, first, second)["people"]).hasSize(1)

        age(yujin, Duration.ofMinutes(6))
        look(yujin)
        assertThat(look(me, first)["people"]).isEmpty()
    }

    @Test
    fun `둘 다 누르면 친구가 되고, 먼저 누른 사람은 다시 볼 때 안다`() {
        val (mine, theirs) = look(me).code() to look(yujin).code()

        assertThat(press(me, theirs).andExpect(status().isOk).json()["friendId"].isNull).isTrue()
        assertThat(look(me, theirs)["people"].single()["pressedByMe"].booleanValue()).isTrue()
        assertThat(look(yujin, mine)["people"].single()["pressedMe"].booleanValue()).isTrue()

        val friendId = press(yujin, mine).andExpect(status().isOk).json()["friendId"]
        assertThat(friends(yujin).single()["id"]).isEqualTo(friendId)
        val seen = look(me, theirs)["people"].single()
        assertThat(seen["friendId"]).isEqualTo(friends(me).single()["id"])
        assertThat(seen["pressedByMe"].booleanValue()).isFalse()
        // 이미 친구면 다시 눌러도 같은 번호다
        assertThat(press(yujin, mine).json()["friendId"]).isEqualTo(friendId)
    }

    @Test
    fun `누른 채로 화면을 닫으면 없던 일이 된다`() {
        val (mine, theirs) = look(me).code() to look(yujin).code()
        press(me, theirs)
        call(DELETE, NEARBY, me)

        look(me).code().let { code ->
            assertThat(code).isNotEqualTo(mine)
            assertThat(press(yujin, code).json()["friendId"].isNull).isTrue()
        }
        assertThat(friends(me)).isEmpty()
    }

    @Test
    fun `차단한 사이는 서로 떠오르지 않고 누를 수도 없다`() {
        val (friendId, _) = createFriendship(me, yujin)
        call(POST, "/api/v1/user-blocks", me, mapOf("friendId" to friendId)).andExpect(status().isNoContent)
        val (mine, theirs) = look(me).code() to look(yujin).code()

        assertThat(look(me, theirs)["people"]).isEmpty()
        assertThat(look(yujin, mine)["people"]).isEmpty()
        press(me, theirs).andExpect(status().isNotFound)
        press(yujin, mine).andExpect(status().isNotFound)
    }

    @Test
    fun `가까이 있는 사람이 연 방도 떠오른다`() {
        val room = call(POST, "/api/v1/friend-rooms", yujin, mapOf("name" to "입사 동기")).json()
        val token = room["url"].textValue().substringAfterLast('/')
        call(POST, "/api/v1/friend-rooms/open/$token/join", createUser()).andExpect(status().isOk)

        val seen = look(me, look(yujin).code())["rooms"].single()

        assertThat(seen["token"].textValue()).isEqualTo(token)
        assertThat(seen["name"].textValue()).isEqualTo("입사 동기")
        assertThat(seen["hostName"].textValue()).isEqualTo("최유진")
        assertThat(seen["memberCount"].intValue()).isEqualTo(2)
    }

    @Test
    fun `닫지 못하고 꺼진 화면은 다음 날 지운다`() {
        val theirs = look(yujin).code()
        look(me)
        press(me, theirs)

        friendCleanupService.deleteExpired(LocalDateTime.now().plusDays(2))

        val left = transactionTemplate.execute {
            listOf("NearbyPerson", "NearbyPress").sumOf {
                entityManager.createQuery("SELECT COUNT(n) FROM $it n WHERE n.user.id IN (:ids)", Long::class.javaObjectType)
                    .setParameter("ids", listOf(me, yujin)).singleResult
            }
        }
        assertThat(left).isZero()
    }

    private fun look(userId: Long, vararg codes: String): JsonNode =
        call(POST, NEARBY, userId, mapOf("codes" to codes.toList())).andExpect(status().isOk).json()

    private fun press(userId: Long, code: String): ResultActions = call(POST, "$NEARBY/$code/press", userId)

    private fun friends(userId: Long): JsonNode = call(GET, "/api/v1/friends", userId).json()

    private fun JsonNode.code(): String = this["code"].textValue()

    /** 화면을 [ago] 만큼 전부터 켜 둔 것으로 바꾼다 */
    private fun age(userId: Long, ago: Duration) = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("SELECT p FROM NearbyPerson p WHERE p.user.id = :id", NearbyPerson::class.java)
            .setParameter("id", userId).singleResult.run {
                codeIssuedAt -= ago
                seenAt -= ago
            }
    }

    companion object {
        private const val NEARBY = "/api/v1/nearby"
    }
}
