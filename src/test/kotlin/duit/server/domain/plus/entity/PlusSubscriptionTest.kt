package duit.server.domain.plus.entity

import duit.server.domain.common.extensions.toEpochMillis
import duit.server.infrastructure.external.store.StoreSubscription
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

class PlusSubscriptionTest {
    private val now = LocalDateTime.of(2027, 1, 10, 12, 0)
    private val nextMonth = LocalDateTime.of(2027, 2, 10, 12, 0)

    private val subscription = PlusSubscription(user = TestFixtures.user(), store = PlusStore.APPLE, purchaseKey = "1", createdAt = now)

    @Nested
    @DisplayName("언제까지 쓰는지")
    inner class UsableTests {

        @Test
        fun `이어질 구독은 끝나는 때가 지나도 사흘 더 쓴다`() {
            take(autoRenews = true)
            assertThat(subscription.isUsable(nextMonth.plusDays(3).minusSeconds(1))).isTrue()
            assertThat(subscription.isUsable(nextMonth.plusDays(3))).isFalse()
        }

        @Test
        fun `갱신을 껐으면 이미 결제한 때까지만 쓴다`() {
            take(autoRenews = false)
            assertThat(subscription.isUsable(nextMonth.minusSeconds(1))).isTrue()
            assertThat(subscription.isUsable(nextMonth)).isFalse()
        }

        @ParameterizedTest
        @EnumSource(names = ["ON_HOLD", "ENDED"])
        fun `환불하거나 결제하지 못했으면 기간이 남았어도 바로 끝난다`(status: PlusStatus) {
            take(autoRenews = true)
            take(status = status, at = now.plusDays(1))
            assertThat(subscription.isUsable(now.plusDays(1))).isFalse()
        }

        @Test
        fun `스토어가 모른다고 해도 결제한 기간에는 계속 쓰고, 기간이 끝난 뒤에도 모르면 끝난다`() {
            take(autoRenews = true)
            takeUnknown(at = now.plusDays(1))
            assertThat(subscription.isUsable(now.plusDays(1))).isTrue()
            assertThat(subscription.nextCheckAt).isEqualTo(now.plusDays(2))

            takeUnknown(at = nextMonth)
            assertThat(subscription.status).isEqualTo(PlusStatus.ENDED)
            assertThat(subscription.isUsable(nextMonth)).isFalse()
            assertThat(subscription.nextCheckAt).isNull()
        }

        private fun takeUnknown(at: LocalDateTime) = subscription.take(null, at, at, dailyQuestions = 60)
    }

    @Nested
    @DisplayName("답을 적는 순서")
    inner class OrderTests {

        @Test
        fun `나중에 물은 답을 적었으면 먼저 물은 답은 버린다`() {
            take(status = PlusStatus.ENDED, at = now.plusMinutes(1))
            take(status = PlusStatus.ACTIVE, at = now)
            assertThat(subscription.status).isEqualTo(PlusStatus.ENDED)
        }

        @Test
        fun `묻는 동안 스토어가 또 바뀌었다고 알렸으면 곧 다시 묻는다`() {
            val notifiedAt = now.plusSeconds(1)
            take()
            ReflectionTestUtils.setField(subscription, "nextCheckAt", notifiedAt)
            subscription.take(answer(), askedAt = now, now = now.plusSeconds(3), dailyQuestions = 60)
            assertThat(subscription.nextCheckAt).isEqualTo(notifiedAt)
        }
    }

    @Nested
    @DisplayName("다시 물을 때")
    inner class CheckTests {

        @ParameterizedTest
        @CsvSource(
            "2027-01-10T18:00, 2027-01-10T18:05", // 결제가 끝나기를 조금 기다린다
            "2027-01-10T12:10, 2027-01-10T13:00", // 아무리 일러도 한 시간 뒤
            "2027-02-10T12:00, 2027-01-11T12:00", // 아무리 늦어도 하루 뒤
        )
        fun `기간이 끝나고 조금 뒤에, 그러나 한 시간에서 하루 사이에 다시 묻는다`(expiresAt: LocalDateTime, nextCheckAt: LocalDateTime) {
            subscription.take(answer(expiresAt = expiresAt), now, now, dailyQuestions = 60)
            assertThat(subscription.nextCheckAt).isEqualTo(nextCheckAt)
        }

        @Test
        fun `결제가 밀린 것은 하루에 한 번 묻고, 끝난 것은 묻지 않는다`() {
            take(status = PlusStatus.ON_HOLD)
            assertThat(subscription.nextCheckAt).isEqualTo(now.plusDays(1))
            take(status = PlusStatus.ENDED, at = now.plusDays(1))
            assertThat(subscription.nextCheckAt).isNull()
        }

        @Test
        fun `듣지 못하면 갈수록 뜸하게, 여섯 시간마다까지 묻는다`() {
            take()
            val waits = (1..9).map { subscription.failCheck(now).let { Duration.between(now, subscription.nextCheckAt).toMinutes() } }
            assertThat(waits).containsExactly(5, 10, 20, 40, 80, 160, 320, 360, 360)
            assertThat(subscription.isUsable(nextMonth)).isTrue()

            take(at = now.plusDays(1))
            assertThat(subscription.checkFailures).isZero()
        }

        @Test
        fun `받았다고 알리지 못하고 있으면 답을 들어도 계속 센다`() {
            take()
            subscription.failCheck(now)
            subscription.take(answer().copy(needsAcknowledgement = true), now.plusMinutes(5), now.plusMinutes(5), dailyQuestions = 60)
            assertThat(subscription.failCheck(now)).isEqualTo(2)
        }
    }

    @Test
    fun `약속한 질문 수는 새 기간을 결제할 때만 바뀐다`() {
        subscription.take(answer(), now, now, dailyQuestions = 60)
        subscription.take(answer(), now.plusDays(1), now.plusDays(1), dailyQuestions = 40)
        assertThat(subscription.dailyQuestions).isEqualTo(60)

        subscription.take(answer(expiresAt = nextMonth.plusMonths(1)), nextMonth, nextMonth, dailyQuestions = 40)
        assertThat(subscription.dailyQuestions).isEqualTo(40)
    }

    private fun take(status: PlusStatus = PlusStatus.ACTIVE, autoRenews: Boolean = true, at: LocalDateTime = now) =
        subscription.take(answer(status, autoRenews), at, at, dailyQuestions = 60)

    private fun answer(status: PlusStatus = PlusStatus.ACTIVE, autoRenews: Boolean = true, expiresAt: LocalDateTime = nextMonth) =
        StoreSubscription(status, autoRenews, Instant.ofEpochMilli(expiresAt.toEpochMillis()))
}
