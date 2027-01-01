package duit.server.domain.plus.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.plus.FakeStore
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.entity.PlusSubscription
import duit.server.domain.plus.repository.PlusSubscriptionRepository
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.support.CommittedIntegrationTestSupport
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("듀잇 플러스 구독을 스토어와 맞추기")
class PlusSubscriptionServiceTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var repository: PlusSubscriptionRepository

    @Autowired
    private lateinit var writer: PlusSubscriptionWriter

    @Autowired
    private lateinit var planService: PlusPlanService

    private val apple = FakeStore(PlusStore.APPLE)
    private val google = FakeStore(PlusStore.GOOGLE)
    private val discord = mockk<DiscordService>(relaxed = true)
    private val nextMonth = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS)
    private lateinit var service: PlusSubscriptionService
    private var userId = 0L

    @BeforeEach
    fun setUp() {
        service = PlusSubscriptionService(listOf(apple, google), repository, writer, discord)
        userId = createUser()
    }

    @Nested
    @DisplayName("산 것을 등록하기")
    inner class RegisterTests {

        @Test
        fun `산 구독을 이으면 플러스를 쓰고, 같은 구매를 다시 보내도 하나다`() {
            apple.answers["p1"] = FakeStore.active(nextMonth)
            repeat(2) { register(userId, "p1") }

            val plus = planService.getPlus(userId)
            assertThat(plus.plus).isTrue()
            assertThat(plus.itemSlots).isEqualTo(100)
            assertThat(plus.dailyQuestions).isEqualTo(60)
            assertThat(plus.subscription!!.store).isEqualTo(PlusStore.APPLE)
            assertThat(plus.subscription!!.autoRenews).isTrue()
            assertThat(repository.findAllByUserId(userId)).hasSize(1)
        }

        @Test
        fun `이미 끝난 구독이면 플러스가 되지 않고, 적어 두지도 않는다`() {
            apple.answers["p1"] = FakeStore.active(nextMonth).copy(status = PlusStatus.ENDED)
            register(userId, "p1")

            assertThat(planService.planOf(userId)).isEqualTo(planService.free)
            assertThat(repository.findAllByUserId(userId)).isEmpty()
        }

        @Test
        fun `스토어가 아직 모르는 구매면 다시 보내게 하고, 쓰던 구독이면 그대로 쓴다`() {
            assertRefused(ErrorCode.PLUS_STORE_UNAVAILABLE) { register(userId, "p1") }
            assertThat(repository.findAllByUserId(userId)).isEmpty()

            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            apple.answers.clear()
            register(userId, "p1")
            assertThat(planService.planOf(userId).isPlus).isTrue()
        }

        @Test
        fun `다른 회원이 쓰고 있으면 복원을 눌러야 옮기고, 하루에 한 번만 옮긴다`() {
            val other = createUser()
            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")

            assertRefused(ErrorCode.PLUS_LINKED_TO_OTHER) { register(other, "p1") }
            assertThat(planService.planOf(userId).isPlus).isTrue()

            register(other, "p1", move = true)
            assertThat(planService.planOf(userId).isPlus).isFalse()
            assertThat(planService.planOf(other).isPlus).isTrue()

            assertRefused(ErrorCode.PLUS_LINKED_TO_OTHER) { register(userId, "p1", move = true) }
            change("p1") { it.moveTo(it.user, LocalDateTime.now().minusDays(1)) }
            register(userId, "p1", move = true)
            assertThat(planService.planOf(userId).isPlus).isTrue()
        }

        @Test
        fun `다른 회원이 쓰던 구독이 끝났으면 다시 구독한 회원이 바로 쓴다`() {
            val other = createUser()
            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            apple.answers["p1"] = FakeStore.active(nextMonth).copy(status = PlusStatus.ENDED)
            service.receiveNotification(PlusStore.APPLE, "p1")
            service.checkDue(LocalDateTime.now().plusSeconds(1))

            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(other, "p1")

            assertThat(planService.planOf(other).isPlus).isTrue()
            assertThat(planService.planOf(userId).isPlus).isFalse()
        }

        @Test
        fun `결제가 밀린 구독은 다른 회원이 등록해도 옮기지 않는다`() {
            val other = createUser()
            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            apple.answers["p1"] = FakeStore.active(nextMonth).copy(status = PlusStatus.ON_HOLD)
            listOf(false, true).forEach { register(other, "p1", move = it) }
            assertThat(planService.getPlus(other).subscription).isNull()

            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            assertThat(planService.planOf(userId).isPlus).isTrue()
        }

        @Test
        fun `다시 구독해서 구매가 바뀌면 전 구매는 끝난다`() {
            google.answers["old"] = FakeStore.active(nextMonth)
            register(userId, "old", PlusStore.GOOGLE)
            google.answers["new"] = FakeStore.active(nextMonth).copy(replacedKey = "old")
            register(userId, "new", PlusStore.GOOGLE)

            assertThat(find("old", PlusStore.GOOGLE).status).isEqualTo(PlusStatus.ENDED)
            assertThat(find("old", PlusStore.GOOGLE).nextCheckAt).isNull()
            assertThat(planService.getPlus(userId).plus).isTrue()
        }

        @Test
        fun `스토어가 답하지 않으면 503 이고, 스토어에 자꾸 묻게 하면 잠시 막는다`() {
            apple.down = true
            repeat(20) { assertRefused(ErrorCode.PLUS_STORE_UNAVAILABLE) { register(userId, "p1") } }
            assertRefused(ErrorCode.TOO_MANY_ATTEMPTS) { register(userId, "p1") }
            assertThat(apple.asked).hasSize(20)
            assertThat(repository.findAllByUserId(userId)).isEmpty()
            verifyAlerted(times = 1)
        }

        @Test
        fun `물어볼 키가 없는 스토어에서 산 것은 받지 않는다`() {
            apple.isConfigured = false
            assertThat(service.openStores).containsExactly(PlusStore.GOOGLE)
            assertRefused(ErrorCode.FEATURE_NOT_READY) { register(userId, "p1") }
            assertThatThrownBy { register(userId, "p1", PlusStore.GIFT) }.isInstanceOf(IllegalArgumentException::class.java)
        }

        @Test
        fun `받았다고 스토어에 알리고, 알리지 못했으면 다시 물을 때 알린다`() {
            google.answers["p1"] = FakeStore.active(nextMonth).copy(needsAcknowledgement = true)
            register(userId, "p1", PlusStore.GOOGLE)
            assertThat(google.acknowledged).containsExactly("p1")

            google.refusesAcknowledgement = true
            google.answers["p2"] = FakeStore.active(nextMonth).copy(needsAcknowledgement = true)
            register(userId, "p2", PlusStore.GOOGLE)
            assertThat(planService.planOf(userId).isPlus).isTrue()

            google.refusesAcknowledgement = false
            service.checkDue(LocalDateTime.now().plusSeconds(1))
            assertThat(google.acknowledged).containsExactly("p1", "p2")
        }
    }

    @Nested
    @DisplayName("다시 묻기")
    inner class CheckTests {

        @Test
        fun `스토어가 바뀌었다고 알리면 곧 물어 보고, 환불했으면 바로 끝난다`() {
            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            service.checkDue()
            assertThat(apple.asked).hasSize(1) // 아직 물을 때가 아니다

            apple.answers["p1"] = FakeStore.active(nextMonth).copy(status = PlusStatus.ENDED)
            service.receiveNotification(PlusStore.APPLE, "p1")
            assertThat(planService.planOf(userId).isPlus).isTrue() // 알림의 말은 믿지 않는다
            service.checkDue(LocalDateTime.now().plusSeconds(1))

            assertThat(planService.planOf(userId).isPlus).isFalse()
            service.checkDue(LocalDateTime.now().plusYears(1))
            assertThat(apple.asked).hasSize(2) // 끝난 것은 다시 묻지 않는다
        }

        @Test
        fun `읽을 수 없는 알림과 모르는 구매의 알림은 버린다`() {
            listOf(FakeStore.UNREADABLE, "", "unknown").forEach { service.receiveNotification(PlusStore.APPLE, it) }
            assertThat(repository.findAllByUserId(userId)).isEmpty()
        }

        @Test
        fun `결제가 밀린 구독은 쓸 수 없지만 화면에는 보인다`() {
            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            apple.answers["p1"] = FakeStore.active(nextMonth).copy(status = PlusStatus.ON_HOLD)
            service.checkDue(LocalDateTime.now().plusDays(2))

            val plus = planService.getPlus(userId)
            assertThat(plus.plus).isFalse()
            assertThat(plus.dailyQuestions).isEqualTo(planService.free.dailyQuestions)
            assertThat(plus.subscription!!.status).isEqualTo(PlusStatus.ON_HOLD)
        }

        @Test
        fun `스토어가 멈추면 쓰던 대로 두고, 그 스토어에는 한 번만 물어 보고, 다른 스토어에는 묻는다`() {
            listOf("p1", "p2", "p3").forEach {
                apple.answers[it] = FakeStore.active(nextMonth)
                register(userId, it)
            }
            google.answers["g1"] = FakeStore.active(nextMonth)
            register(userId, "g1", PlusStore.GOOGLE)
            apple.asked.clear()
            google.asked.clear()
            apple.down = true

            service.checkDue(LocalDateTime.now().plusDays(2))

            assertThat(apple.asked).hasSize(1)
            assertThat(google.asked).containsExactly("g1")
            assertThat(planService.planOf(userId).isPlus).isTrue()
        }

        @Test
        fun `오래 답하지 않으면 운영자에게 한 번 알리고, 멈춘 동안에는 같은 것에 계속 물어 본다`() {
            listOf("p1", "p2").forEach {
                apple.answers[it] = FakeStore.active(nextMonth)
                register(userId, it)
            }
            apple.asked.clear()
            apple.down = true

            repeat(8) { service.checkDue(LocalDateTime.now().plusDays(2)) }

            assertThat(apple.asked.distinct()).hasSize(1)
            verifyAlerted(times = 1)
        }

        @Test
        fun `받았다고 알리지 못해도 다른 구독에는 계속 묻고, 오래 알리지 못하면 운영자에게 알린다`() {
            google.refusesAcknowledgement = true
            google.answers["g1"] = FakeStore.active(nextMonth).copy(needsAcknowledgement = true)
            google.answers["g2"] = FakeStore.active(nextMonth)
            listOf("g1", "g2").forEach { register(userId, it, PlusStore.GOOGLE) }
            google.asked.clear()

            repeat(5) { service.checkDue(LocalDateTime.now().plusDays(2)) }
            assertThat(google.asked).contains("g1", "g2")
            verifyAlerted(times = 0)

            service.checkDue(LocalDateTime.now().plusDays(2))
            verifyAlerted(times = 1)
        }

        @Test
        fun `묻는 사이에 탈퇴한 회원은 건너뛴다`() {
            apple.answers["p1"] = FakeStore.active(nextMonth)
            register(userId, "p1")
            val id = find("p1").id!!
            transactionTemplate.executeWithoutResult { repository.deleteById(id) }

            writer.take(id, FakeStore.active(nextMonth), LocalDateTime.now())
            assertThat(writer.failCheck(id)).isZero()
        }
    }

    @Test
    fun `운영자가 준 기간이 더 길어도 앞으로 결제될 구독을 보여 준다`() {
        apple.answers["p1"] = FakeStore.active(nextMonth)
        register(userId, "p1")
        writer.give(userId, lastDay = LocalDate.now().plusYears(1))
        assertThat(planService.getPlus(userId).subscription!!.store).isEqualTo(PlusStore.APPLE)

        apple.answers["p1"] = FakeStore.active(nextMonth, autoRenews = false)
        register(userId, "p1")
        assertThat(planService.getPlus(userId).subscription!!.store).isEqualTo(PlusStore.GIFT)
    }

    @Test
    fun `질문 수를 줄여도 이미 결제한 기간에는 약속한 만큼 묻고, 늘리면 바로 늘어난다`() {
        apple.answers["p1"] = FakeStore.active(nextMonth)
        register(userId, "p1")

        assertThat(planServiceWith(plusDailyMessages = 40).planOf(userId).dailyQuestions).isEqualTo(60)
        assertThat(planServiceWith(plusDailyMessages = 80).planOf(userId).dailyQuestions).isEqualTo(80)
    }

    private fun planServiceWith(plusDailyMessages: Int) =
        PlusPlanService(repository, PlusProperties(), AssistantProperties(limits = AssistantProperties.Limits(plusDailyMessages = plusDailyMessages)))

    private fun register(userId: Long, purchase: String, store: PlusStore = PlusStore.APPLE, move: Boolean = false) =
        service.register(userId, store, purchase, move)

    private fun find(purchase: String, store: PlusStore = PlusStore.APPLE): PlusSubscription =
        repository.findById(repository.findId(store, purchase)!!).orElseThrow()

    private fun change(purchase: String, block: (PlusSubscription) -> Unit) =
        transactionTemplate.executeWithoutResult { block(find(purchase)) }

    private fun verifyAlerted(times: Int) =
        verify(exactly = times) { discord.sendServerErrorNotification("PLUS_CHECK_ERROR", any(), any(), any(), any()) }

    private fun assertRefused(errorCode: ErrorCode, block: () -> Unit) {
        assertThatThrownBy(block).isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.errorCode).isEqualTo(errorCode) }
    }
}
