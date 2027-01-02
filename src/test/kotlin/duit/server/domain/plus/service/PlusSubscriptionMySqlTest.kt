package duit.server.domain.plus.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.domain.plus.FakeStore
import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.repository.PlusSubscriptionRepository
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.support.MySqlIntegrationTestSupport
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.RepeatedTest
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("듀잇 플러스 구독을 한꺼번에 등록하고 다시 묻기 (MySQL)")
class PlusSubscriptionMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var repository: PlusSubscriptionRepository

    @Autowired
    private lateinit var writer: PlusSubscriptionWriter

    private val google = FakeStore(PlusStore.GOOGLE)
    private val service by lazy { PlusSubscriptionService(listOf(google), repository, writer, mockk<DiscordService>(relaxed = true)) }
    private val nextMonth = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS)
    private val purchase = UUID.randomUUID().toString()

    @RepeatedTest(3)
    fun `같은 구매를 여러 회원이 한꺼번에 등록하면 한 사람만 쓴다`() {
        google.answers[purchase] = FakeStore.active(nextMonth)
        val users = List(3) { createUser() }

        val results = concurrently(6) { service.register(users[it % 3], PlusStore.GOOGLE, purchase, move = false) }

        val refused = results.mapNotNull { it.exceptionOrNull() }
        assertThat(refused).hasSize(4).allSatisfy { assertThat((it as ApiException).errorCode).isEqualTo(ErrorCode.PLUS_LINKED_TO_OTHER) }
        assertThat(users.count { repository.findPromisedQuestions(it, LocalDateTime.now()) != null }).isEqualTo(1)
    }

    @RepeatedTest(3)
    fun `등록하고, 옮기고, 다시 묻고, 알림을 받는 일이 겹쳐도 서로 막지 않는다`() {
        val old = "$purchase-old"
        google.answers[old] = FakeStore.active(nextMonth)
        val (first, second) = List(2) { createUser() }
        service.register(first, PlusStore.GOOGLE, old, move = false)
        google.answers[purchase] = FakeStore.active(nextMonth).copy(replacedKey = old)

        // 적게 겹치면 잠그는 순서가 엇갈려도 거의 드러나지 않는다
        val results = concurrently(16) {
            when (it % 4) {
                0 -> service.register(first, PlusStore.GOOGLE, purchase, move = false)
                1 -> service.register(second, PlusStore.GOOGLE, purchase, move = true)
                2 -> service.receiveNotification(PlusStore.GOOGLE, if (it < 4) old else purchase)
                else -> service.checkDue(LocalDateTime.now().plusDays(2))
            }
        }

        assertThat(results.mapNotNull { it.exceptionOrNull() }).allSatisfy {
            assertThat((it as ApiException).errorCode).isEqualTo(ErrorCode.PLUS_LINKED_TO_OTHER) // 방금 옮긴 것을 되돌리려 했다
        }
        val subscriptions = listOf(first, second).flatMap(repository::findAllByUserId).associateBy { it.purchaseKey }
        assertThat(subscriptions.keys).containsExactlyInAnyOrder(old, purchase)
        assertThat(subscriptions.getValue(purchase).status).isEqualTo(PlusStatus.ACTIVE)
    }
}
