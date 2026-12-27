package duit.server.domain.wake.controller

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.domain.wake.service.WakeHelperService
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WakeClient
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

@DisplayName("/api/v1/wake/helper, /api/v1/wake/requests - 깨워 줄 사람")
class WakeHelperIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var fcmService: FCMService

    @Autowired
    private lateinit var wakeHelperService: WakeHelperService

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val ward by lazy { WardClient(objectMapper, ::call) }
    private var harin: Long = 0
    private var sua: Long = 0

    /** 하린의 친구 목록에서 수아를 가리키는 번호 */
    private var suaId: Long = 0

    /** 수아의 친구 목록에서 하린을 가리키는 번호 */
    private var harinId: Long = 0

    @BeforeEach
    fun setUp() {
        harin = createPerson("강하린")
        sua = createPerson("윤수아")
        createFriendship(harin, sua).let { (mine, theirs) -> suaId = mine; harinId = theirs }
    }

    @Nested
    @DisplayName("부탁하기")
    inner class Ask {

        @Test
        fun `부탁받은 사람에게 알리고, 받아 주기 전까지 기다리는 중으로 보인다`() {
            val answer = wake.ask(harin, friendId = suaId).andExpect(status().isOk).json()["helper"]
            wake.ask(harin, friendId = suaId).andExpect(status().isOk)

            assertThat(answer["name"].textValue()).isEqualTo("윤수아")
            assertThat(answer["friendId"].longValue()).isEqualTo(suaId)
            assertThat(answer["wardMemberId"].isNull).isTrue()
            assertThat(answer["state"].textValue()).isEqualTo("WAITING")
            assertThat(wake.helper(harin)).isEqualTo(answer)

            val notice = messagesTo(sua).single()
            assertThat(notice.type).isEqualTo(AlarmType.WAKE_HELP_REQUEST)
            assertThat(notice.title).isEqualTo("강하린님이 깨워 달라고 해요")
            assertThat(notice.body).isEqualTo("알람에 10분 동안 답이 없으면 알려 드려요")
            assertThat(notice.link).isEqualTo("/wake/requests")
            val request = wake.requests(sua).single()
            assertThat(request["name"].textValue()).isEqualTo("강하린")
            assertThat(request["accepted"].booleanValue()).isFalse()
            assertThat(request["lastAlert"].isNull).isTrue()
        }

        @Test
        fun `다른 사람에게 부탁하면 앞의 부탁은 거두고, 돌아오면 받아 준 것이 그대로다`() {
            val yujin = createPerson("최유진")
            val yujinId = createFriendship(harin, yujin).first
            wake.ask(harin, friendId = suaId)
            wake.accept(sua)

            wake.ask(harin, friendId = yujinId).andExpect(status().isOk)
            assertThat(wake.helper(harin)!!["name"].textValue()).isEqualTo("최유진")
            assertThat(wake.requests(sua)).isEmpty()
            assertThat(wake.requests(yujin)).hasSize(1)

            assertThat(wake.ask(harin, friendId = suaId).json()["helper"]["state"].textValue()).isEqualTo("ACCEPTED")
            assertThat(wake.requests(yujin)).isEmpty()
            assertThat(messagesTo(sua)).hasSize(1)
        }

        @Test
        fun `부탁을 거두면 상대의 목록에서 말없이 사라진다`() {
            wake.ask(harin, friendId = suaId)
            val requestId = requestIdTo(sua)

            repeat(2) { wake.release(harin).andExpect(status().isNoContent) }

            assertThat(wake.helper(harin)).isNull()
            assertThat(wake.requests(sua)).isEmpty()
            wake.accept(sua, requestId).andExpect(status().isNotFound)
            assertThat(messagesTo(sua)).hasSize(1)
        }

        @Test
        fun `부탁했다 거두기를 되풀이해도 하루에 한 번만 알린다`() {
            repeat(3) {
                wake.ask(harin, friendId = suaId)
                wake.release(harin)
            }
            assertThat(messagesTo(sua)).hasSize(1)

            rewind("notifiedAt", LocalDateTime.now().minusDays(1))
            wake.ask(harin, friendId = suaId)
            assertThat(messagesTo(sua)).hasSize(2)
        }

        @Test
        fun `같은 병동 사람에게도 부탁할 수 있고, 친구가 아니면 화면에는 병동에서 쓰는 이름이, 알림함에는 가린 이름이 남는다`() {
            val yerin = createPerson("구름이")
            ward.join(ward.open(yerin, myName = "강예린"), harin, "김하린").andExpect(status().isOk)
            val yerinId = memberId(of = "강예린", seenBy = harin)

            val answer = wake.ask(harin, wardMemberId = yerinId).andExpect(status().isOk).json()["helper"]

            assertThat(answer["name"].textValue()).isEqualTo("강예린")
            assertThat(answer["friendId"].isNull).isTrue()
            assertThat(answer["wardMemberId"].longValue()).isEqualTo(yerinId)
            assertThat(messagesTo(yerin).last().title).isEqualTo("김○린님이 깨워 달라고 해요")
            assertThat(wake.requests(yerin).single()["name"].textValue()).isEqualTo("김하린")

            wake.accept(yerin)
            assertThat(messagesTo(harin).last().title).isEqualTo("강○린님이 깨워 주기로 했어요")
        }

        @Test
        fun `친구이면서 같은 병동 사람이면 번호를 둘 다 주고, 어느 번호로 부탁해도 같은 사람이다`() {
            ward.join(ward.open(sua, myName = "수아 간호사"), harin, "김하린").andExpect(status().isOk)
            val memberId = memberId(of = "수아 간호사", seenBy = harin)

            val byFriend = wake.ask(harin, friendId = suaId).json()["helper"]
            val byMember = wake.ask(harin, wardMemberId = memberId).json()["helper"]

            assertThat(byMember).isEqualTo(byFriend)
            assertThat(byFriend["name"].textValue()).isEqualTo("윤수아")
            assertThat(byFriend["friendId"].longValue()).isEqualTo(suaId)
            assertThat(byFriend["wardMemberId"].longValue()).isEqualTo(memberId)
            assertThat(messagesTo(sua).filter { it.type == AlarmType.WAKE_HELP_REQUEST }).hasSize(1)
        }

        @Test
        fun `부탁할 수 없는 사람은 거절한다`() {
            ward.open(harin)
            wake.ask(harin).andExpect(status().isBadRequest)
            wake.ask(harin, friendId = suaId, wardMemberId = 1).andExpect(status().isBadRequest)
            wake.ask(harin, wardMemberId = memberId(of = "강예린", seenBy = harin)).andExpect(status().isBadRequest)
            wake.ask(harin, friendId = harinId).andExpect(status().isNotFound)
            wake.ask(harin, wardMemberId = 9_999_999).andExpect(status().isNotFound)
            assertThat(wake.helper(harin)).isNull()
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `나를 차단한 사람에게는 닿지 않지만 기다리는 중으로 보이고, 내가 차단한 사람에게는 부탁할 수 없다`(accepted: Boolean) {
            ward.join(ward.open(sua, myName = "수아 간호사"), harin, "김하린").andExpect(status().isOk)
            wake.ask(harin, friendId = suaId)
            if (accepted) wake.accept(sua)
            block(sua, friendId = harinId)

            // 깨워 주기로 했던 부탁이 기다리는 중으로 되돌아가면 차단한 것이 드러난다
            assertThat(wake.helper(harin)?.get("state")?.textValue()).isEqualTo(if (accepted) null else "WAITING")
            val harinSeesSua = memberId(of = "수아 간호사", seenBy = harin)
            assertThat(wake.ask(harin, wardMemberId = harinSeesSua).andExpect(status().isOk).json()["helper"]["state"].textValue()).isEqualTo("WAITING")
            assertThat(wake.requests(sua)).isEmpty()
            assertThat(messagesTo(sua).filter { it.type == AlarmType.WAKE_HELP_REQUEST }).hasSize(1)

            wake.ask(sua, wardMemberId = memberId(of = "김하린", seenBy = sua)).andExpect(status().isConflict)
        }
    }

    @Nested
    @DisplayName("부탁에 답하기")
    inner class Answer {

        private var requestId: Long = 0

        @BeforeEach
        fun ask() {
            wake.ask(harin, friendId = suaId).andExpect(status().isOk)
            requestId = requestIdTo(sua)
        }

        @Test
        fun `받아 주면 부탁한 사람에게 한 번 알리고 켜진다`() {
            repeat(2) { wake.accept(sua, requestId).andExpect(status().isNoContent) }

            assertThat(wake.requests(sua).single()["accepted"].booleanValue()).isTrue()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("ACCEPTED")
            val notice = messagesTo(harin).single()
            assertThat(notice.type).isEqualTo(AlarmType.WAKE_HELP_ACCEPTED)
            assertThat(notice.title).isEqualTo("윤수아님이 깨워 주기로 했어요")
            assertThat(notice.body).isEqualTo("알람에 10분 동안 답이 없으면 윤수아님에게 알려요")
            assertThat(notice.link).isEqualTo("/wake/helper")
        }

        @Test
        fun `받아 준 사람이 알림을 끄거나 로그아웃하면 알릴 수 없다고 보인다`() {
            wake.accept(sua, requestId)

            allowPush(sua, false)
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("UNREACHABLE")
            allowPush(sua, true)
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("ACCEPTED")
            transactionTemplate.executeWithoutResult { entityManager.find(User::class.java, sua).deviceTokens.clear() }
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("UNREACHABLE")
        }

        @Test
        fun `거절해도 부탁한 사람에게는 기다리는 중으로 보이고, 한 달 동안은 다시 부탁해도 보이지 않는다`() {
            repeat(2) { wake.decline(sua, requestId).andExpect(status().isNoContent) }
            assertThat(wake.requests(sua)).isEmpty()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("WAITING")

            wake.release(harin)
            wake.ask(harin, friendId = suaId).andExpect(status().isOk)
            assertThat(wake.requests(sua)).isEmpty()
            assertThat(messagesTo(sua)).hasSize(1)

            rewind("notifiedAt", LocalDateTime.now().minusDays(30))
            rewind("declinedAt", LocalDateTime.now().minusDays(30))
            wake.ask(harin, friendId = suaId).andExpect(status().isOk)
            assertThat(wake.requests(sua)).hasSize(1)
            assertThat(messagesTo(sua)).hasSize(2)
            assertThat(messagesTo(harin)).isEmpty()
        }

        @Test
        fun `잘못 거절했으면 되돌려 받아 줄 수 있다`() {
            wake.decline(sua, requestId)

            wake.accept(sua, requestId).andExpect(status().isNoContent)

            assertThat(wake.requests(sua).single()["accepted"].booleanValue()).isTrue()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("ACCEPTED")
        }

        @Test
        fun `깨워 주기로 했다가 그만두면 부탁한 사람에게 알리고, 다시 부탁할 수 있다`() {
            wake.accept(sua, requestId)

            repeat(2) { wake.decline(sua, requestId).andExpect(status().isNoContent) }

            assertThat(wake.helper(harin)).isNull()
            val notice = messagesTo(harin).last()
            assertThat(messagesTo(harin).map { it.type }).containsExactly(AlarmType.WAKE_HELP_ACCEPTED, AlarmType.WAKE_HELP_ENDED)
            assertThat(notice.title).isEqualTo("윤수아님이 이제 깨워 주기 어려워요")
            assertThat(notice.link).isEqualTo("/wake/helper")

            wake.ask(harin, friendId = suaId)
            // 그만둔다는 요청이 늦게 한 번 더 왔다
            wake.decline(sua, requestId).andExpect(status().isNoContent)
            assertThat(wake.requests(sua).single()["accepted"].booleanValue()).isFalse()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("WAITING")
            assertThat(messagesTo(sua).map { it.type }).containsExactly(AlarmType.WAKE_HELP_REQUEST, AlarmType.WAKE_HELP_REQUEST)
        }

        @Test
        fun `상대가 거둔 줄 모르고 그만둬도, 다시 부탁받으면 새로 받아 줘야 켜진다`() {
            wake.accept(sua, requestId)
            wake.release(harin)

            wake.decline(sua, requestId).andExpect(status().isNoContent)

            assertThat(messagesTo(harin).map { it.type }).containsExactly(AlarmType.WAKE_HELP_ACCEPTED)
            wake.ask(harin, friendId = suaId)
            assertThat(wake.requests(sua).single()["accepted"].booleanValue()).isFalse()
        }

        @Test
        fun `친구를 끊으면 부탁도 없는 것이 된다`() {
            call(DELETE, "/api/v1/friends/$harinId", sua).andExpect(status().isNoContent)

            assertThat(wake.helper(harin)).isNull()
            assertThat(wake.requests(sua)).isEmpty()
            wake.accept(sua, requestId).andExpect(status().isNotFound)
        }

        @Test
        fun `부탁받지 않은 사람은 답할 수 없다`() {
            val yujin = createPerson("최유진")

            listOf(yujin, harin).forEach {
                wake.accept(it, requestId).andExpect(status().isNotFound)
                wake.decline(it, requestId).andExpect(status().isNoContent)
            }

            assertThat(wake.requests(sua).single()["accepted"].booleanValue()).isFalse()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("WAITING")
        }
    }

    @Nested
    @DisplayName("깨워 주기로 한 사람에게 이제 알릴 수 없을 때")
    inner class Lost {

        @BeforeEach
        fun acceptFromSua() {
            wake.ask(harin, friendId = suaId).andExpect(status().isOk)
            wake.accept(sua).andExpect(status().isNoContent)
        }

        @ParameterizedTest
        @EnumSource(Loss::class)
        fun `저녁에 누구인지 적지 않고 한 번 알린다`(loss: Loss) {
            when (loss) {
                Loss.UNFRIENDED -> unfriend()
                Loss.BLOCKED -> block(sua, friendId = harinId)
                Loss.WITHDRAWN -> call(DELETE, "/api/v1/users", sua).andExpect(status().isNoContent)
            }
            assertThat(wake.helper(harin)).isNull()
            assertThat(ended()).isEmpty()

            repeat(2) { wakeHelperService.endLost() }

            assertThat(ended().map { it.title }).containsExactly("이제 깨워 줄 사람이 없어요")
            assertThat(ended().single().body).isEqualTo("깨워 주기로 한 분에게 더는 알릴 수 없어요. 다른 사람에게 부탁해 주세요")
            assertThat(ended().single().link).isEqualTo("/wake/helper")
            assertThat(wake.helper(harin)).isNull()
        }

        @Test
        fun `병동 사람은 병동을 나가면 알린다`() {
            val yerin = createPerson("구름이")
            ward.join(ward.open(yerin, myName = "강예린"), harin, "김하린").andExpect(status().isOk)
            wake.ask(harin, wardMemberId = memberId(of = "강예린", seenBy = harin)).andExpect(status().isOk)
            wake.accept(yerin).andExpect(status().isNoContent)
            wakeHelperService.endLost()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("ACCEPTED")

            call(POST, "/api/v1/ward/leave", harin, emptyMap<String, Any>()).andExpect(status().isNoContent)
            assertThat(wake.helper(harin)).isNull()
            assertThat(wake.requests(yerin)).isEmpty()
            wakeHelperService.endLost()

            assertThat(ended()).hasSize(1)
        }

        @Test
        fun `저녁이 되기 전에 다시 친구가 되면 그대로 이어진다`() {
            unfriend()
            createFriendship(harin, sua)

            wakeHelperService.endLost()

            assertThat(ended()).isEmpty()
            assertThat(wake.helper(harin)!!["state"].textValue()).isEqualTo("ACCEPTED")
        }

        @Test
        fun `내가 차단했거나 다른 사람에게 부탁했으면 알리지 않는다`() {
            val yujin = createPerson("최유진")
            wake.ask(harin, friendId = createFriendship(harin, yujin).first).andExpect(status().isOk)
            unfriend()
            wakeHelperService.endLost()
            assertThat(wake.helper(harin)!!["name"].textValue()).isEqualTo("최유진")

            wake.accept(yujin)
            block(harin, friendId = wake.helper(harin)!!["friendId"].longValue())
            wakeHelperService.endLost()

            assertThat(ended()).isEmpty()
            assertThat(wake.helper(harin)).isNull()
        }

        private fun unfriend() = call(DELETE, "/api/v1/friends/$harinId", sua).andExpect(status().isNoContent)

        private fun ended() = messagesTo(harin).filter { it.type == AlarmType.WAKE_HELP_ENDED }
    }

    enum class Loss { UNFRIENDED, BLOCKED, WITHDRAWN }

    @Test
    fun `로그인해야 쓸 수 있다`() {
        call(GET, "/api/v1/wake/helper", null).andExpect(status().isUnauthorized)
        call(PUT, "/api/v1/wake/helper", null, mapOf("friendId" to suaId)).andExpect(status().isUnauthorized)
        call(DELETE, "/api/v1/wake/helper", null).andExpect(status().isUnauthorized)
        call(GET, "/api/v1/wake/requests", null).andExpect(status().isUnauthorized)
        call(POST, "/api/v1/wake/requests/1/accept", null).andExpect(status().isUnauthorized)
        call(DELETE, "/api/v1/wake/requests/1", null).andExpect(status().isUnauthorized)
    }

    private fun createPerson(name: String): Long = createUser(name).also {
        call(PUT, "/api/v1/my-profile", it, mapOf("name" to name)).andExpect(status().isOk)
        createDevice(it, pushToken = "phone-$it")
    }

    private fun requestIdTo(helperId: Long): Long = wake.requests(helperId).single()["id"].longValue()

    private fun memberId(of: String, seenBy: Long): Long =
        ward.mine(seenBy)["ward"]["members"].single { it["name"].textValue() == of }["memberId"].longValue()

    private fun block(userId: Long, friendId: Long) =
        call(POST, "/api/v1/user-blocks", userId, mapOf("friendId" to friendId)).andExpect(status().is2xxSuccessful)

    private fun allowPush(userId: Long, push: Boolean) = transactionTemplate.executeWithoutResult {
        entityManager.find(User::class.java, userId).updateSettings(AlarmSettings(push = push), autoAddBookmarkToCalendar = true)
    }

    /** 하린이 한 부탁의 [field] 시각을 [at] 으로 옮긴다 */
    private fun rewind(field: String, at: LocalDateTime) = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("UPDATE WakeHelper h SET h.$field = :at WHERE h.user.id = :userId")
            .setParameter("at", at).setParameter("userId", harin).executeUpdate()
    }
}
