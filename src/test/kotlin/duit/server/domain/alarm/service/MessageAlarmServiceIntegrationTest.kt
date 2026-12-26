package duit.server.domain.alarm.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.entity.V2_VOLUNTEER_INBOX_ALARM_TYPES
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.domain.user.repository.UserRepository
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@DisplayName("MessageAlarmService - 대상이 없는 글 알람")
class MessageAlarmServiceIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var messageAlarmService: MessageAlarmService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var alarmRepository: AlarmRepository

    private val pushSender = mockk<SubscriptionPushSender>()
    private val pushes = mutableListOf<SubscriptionPush>()
    private var sequence = 0

    @BeforeEach
    fun setUp() {
        every { pushSender.sendAfterCommit(any()) } answers { pushes += firstArg<List<SubscriptionPush>>() }
    }

    /** 푸시를 보내는 쪽만 가짜고, [hour] 시에 부른 것처럼 돈다 */
    private fun serviceAt(hour: Int): MessageAlarmService {
        val clock = DeadlineFixtures.clockAt(LocalDate.now().atTime(hour, 0))
        return MessageAlarmService(userRepository, AlarmDelivery(alarmRepository, pushSender, PushQuietHours(enabled = true, clock = clock)))
    }

    private fun user(settings: AlarmSettings? = AlarmSettings()): User {
        val key = "message-${sequence++}"
        return TestFixtures.user(nickname = key, providerId = key, alarmSettings = settings).also(entityManager::persist)
    }

    // 글 알람만의 종류는 아직 없다. 옛 앱이 모르는 종류면 무엇이든 같다
    private fun message(
        user: User,
        title: String = "새 공지가 올라왔어요",
        body: String = "눌러서 확인해 보세요",
        link: String = "/notices/7",
        type: AlarmType = AlarmType.JOB_RECRUITMENT_END,
        data: Map<String, String> = emptyMap(),
    ) = AlarmMessage(user.id!!, type, title, body, link, data)

    private fun alarmsOf(user: User): List<Alarm> {
        entityManager.flush()
        entityManager.clear()
        return alarmRepository.findAll().filter { it.user.id == user.id }
    }

    @Test
    fun `글을 알림함에 남기고, 푸시에는 열 곳과 받은 값을 함께 싣는다`() {
        val nurse = user()

        serviceAt(10).send(listOf(message(nurse, data = mapOf("noticeId" to "7"))))

        val alarm = alarmsOf(nurse).single()
        assertThat(alarm.title).isEqualTo("새 공지가 올라왔어요")
        assertThat(alarm.body).isEqualTo("눌러서 확인해 보세요")
        assertThat(alarm.link).isEqualTo("/notices/7")
        assertThat(listOfNotNull(alarm.event, alarm.jobPosting, alarm.volunteerProgram)).isEmpty()
        assertThat(pushes).containsExactly(
            SubscriptionPush(
                userId = nurse.id!!,
                title = "새 공지가 올라왔어요",
                body = "눌러서 확인해 보세요",
                data = mapOf(
                    "type" to "job_recruitment_end",
                    "link" to "/notices/7",
                    "alarmId" to alarm.id.toString(),
                    "noticeId" to "7",
                ),
            )
        )
    }

    @Test
    fun `받은 값이 종류·링크·알람 번호를 바꾸지 못한다`() {
        val nurse = user()

        serviceAt(10).send(listOf(message(nurse, data = mapOf("type" to "x", "link" to "/x", "alarmId" to "0"))))

        assertThat(pushes.single().data).isEqualTo(
            mapOf("type" to "job_recruitment_end", "link" to "/notices/7", "alarmId" to alarmsOf(nurse).single().id.toString())
        )
    }

    @Test
    fun `푸시를 끈 사람에게는 알림함에만 넣고, 그 사이 탈퇴한 사람에게는 만들지 않는다`() {
        val nurse = user()
        val silent = listOf(user(AlarmSettings(push = false)), user(settings = null))
        val withdrawn = user().also {
            entityManager.flush()
            entityManager.remove(it)
            entityManager.flush()
        }

        serviceAt(10).send((silent + withdrawn + nurse).map { message(it) })

        silent.forEach { user ->
            assertThat(alarmsOf(user).single().pushPending).isFalse()
        }
        assertThat(alarmsOf(withdrawn)).isEmpty()
        assertThat(pushes.map { it.userId }).containsExactly(nurse.id)
    }

    @Test
    fun `조용한 시간이면 아침으로 미루고, 급한 것은 바로 보낸다`() {
        val nurse = user()
        val silent = user(AlarmSettings(push = false))

        serviceAt(23).send(listOf(message(nurse), message(silent)))

        assertThat(pushes).isEmpty()
        assertThat(alarmsOf(nurse).single().pushPending).isTrue()
        // 푸시를 끈 사람의 알람은 아침에도 보내지 않는다
        assertThat(alarmsOf(silent).single().pushPending).isFalse()

        serviceAt(23).send(listOf(message(nurse, title = "지금 확인해 주세요")), urgent = true)

        assertThat(pushes.map { it.title }).containsExactly("지금 확인해 주세요")
        assertThat(alarmsOf(nurse).associate { it.title to it.pushPending })
            .isEqualTo(mapOf("새 공지가 올라왔어요" to true, "지금 확인해 주세요" to false))
    }

    @Test
    fun `한 번에 여러 건이면 푸시는 사람마다 한 건으로 묶고, 급한 것은 묶지 않는다`() {
        val nurse = user()
        val other = user()
        val messages = listOf(message(nurse, title = "첫째"), message(nurse, title = "둘째"), message(other, title = "셋째"))

        serviceAt(10).send(messages)

        assertThat(alarmsOf(nurse)).hasSize(2)
        assertThat(pushes.associate { it.userId to (it.title to it.body) }).isEqualTo(
            mapOf(
                nurse.id to ("새 알림 2건" to "첫째 외 1건"),
                other.id to ("셋째" to "눌러서 확인해 보세요"),
            )
        )
        assertThat(pushes.first { it.userId == nurse.id }.data)
            .isEqualTo(mapOf("type" to "subscription_digest", "count" to "2", "tab" to "all"))

        pushes.clear()
        serviceAt(10).send(messages, urgent = true)

        assertThat(pushes.map { it.title }).containsExactly("첫째", "둘째", "셋째")
    }

    @Test
    fun `긴 글은 칸에 맞게 줄이고, 줄이면 열 수 없는 링크는 받지 않는다`() {
        val nurse = user()

        serviceAt(10).send(listOf(message(nurse, title = "가".repeat(200), body = "나".repeat(500), link = "/" + "a".repeat(199))))

        val alarm = alarmsOf(nurse).single()
        assertThat(alarm.title).hasSize(Alarm.TITLE_LENGTH).endsWith("…")
        assertThat(alarm.body).hasSize(Alarm.BODY_LENGTH).endsWith("…")
        assertThat(alarm.link).hasSize(Alarm.LINK_LENGTH)
        assertThatIllegalArgumentException().isThrownBy {
            serviceAt(10).send(listOf(message(nurse, link = "/" + "a".repeat(200))))
        }
    }

    @Test
    fun `이미 배포된 앱이 대상과 함께 받는 종류로는 보낼 수 없다`() {
        val nurse = user()

        V2_VOLUNTEER_INBOX_ALARM_TYPES.forEach { type ->
            assertThatIllegalArgumentException().isThrownBy { serviceAt(10).send(listOf(message(nurse, type = type))) }
        }

        assertThat(alarmsOf(nurse)).isEmpty()
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun `알람이 생긴 일과 함께 커밋되도록 트랜잭션 안에서만 부른다`() {
        val message = AlarmMessage(userId = 1L, type = AlarmType.JOB_RECRUITMENT_END, title = "제목", body = "내용", link = "/")

        assertThatThrownBy { messageAlarmService.send(listOf(message)) }.isInstanceOf(IllegalTransactionStateException::class.java)
    }
}
