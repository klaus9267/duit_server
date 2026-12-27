package duit.server.domain.wake.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.wake.entity.WakeAlarmKind
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WakeClient
import duit.server.support.WakeClient.Alarm
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

@DisplayName("WakeCleanupService - 지난 알람과 부탁 지우기")
class WakeCleanupServiceIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var fcmService: FCMService

    @Autowired
    private lateinit var wakeCleanupService: WakeCleanupService

    @Autowired
    private lateinit var wakeAlarmRepository: WakeAlarmRepository

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val now = LocalDateTime.now()
    private val today = now.toLocalDate()

    @Test
    fun `울린 지 하루가 지난 알람만 지운다`() {
        val harin = createUser("하린")
        wake.handOver(harin, createDevice(harin), Alarm(today, now.plusHours(1)), Alarm(today, now.plusHours(2), WakeAlarmKind.NAP), Alarm(today.plusDays(1), now.plusDays(1)))
        wake.moveAlarm(harin, today, now.minusHours(25))
        wake.moveAlarm(harin, today, now.minusHours(23), WakeAlarmKind.NAP)

        assertThat(wakeCleanupService.deleteOld(now)).isEqualTo(1)

        assertThat(wakeAlarmRepository.findAllByUser(harin).map { it.dutyDate to it.kind })
            .containsExactlyInAnyOrder(today to WakeAlarmKind.NAP, today.plusDays(1) to WakeAlarmKind.WAKE)
    }

    @Test
    fun `거둔 지 한 달이 지난 부탁과 이제 모르는 사이의 부탁을 지운다`() {
        val harin = createUser("하린")
        fun askFriend(): Long = createUser().also { wake.ask(harin, friendId = createFriendship(harin, it).first).andExpect(status().isOk) }
        val releasedLongAgo = askFriend()
        val justReleased = askFriend()
        val justDeclined = askFriend().also(wake::decline)
        val stranger = askFriend()
        call(DELETE, "/api/v1/friends/${wake.helper(harin)!!["friendId"]}", harin).andExpect(status().isNoContent)
        val ward = WardClient(objectMapper, ::call)
        val yerin = createUser("예린")
        ward.join(ward.open(yerin), harin, "김하린").andExpect(status().isOk)
        val yerinId = ward.mine(harin)["ward"]["members"].first { it["owner"].booleanValue() }["memberId"].longValue()
        wake.ask(harin, wardMemberId = yerinId).andExpect(status().isOk)
        // 부탁한 지는 모두 오래됐다
        listOf(releasedLongAgo, justReleased, justDeclined, stranger, yerin).forEach { rewind("requestedAt", harin, it) }
        listOf(releasedLongAgo, justDeclined).forEach { rewind("releasedAt", harin, it) }

        assertThat(wakeCleanupService.deleteOld(now)).isEqualTo(2)

        assertThat(helpersOf(harin)).containsExactlyInAnyOrder(justReleased, justDeclined, yerin).doesNotContain(stranger)
    }

    /** [field] 를 한 달이 넘은 때로 바꾼다 */
    private fun rewind(field: String, userId: Long, helperId: Long) = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("UPDATE WakeHelper h SET h.$field = :at WHERE h.user.id = :userId AND h.helper.id = :helperId")
            .setParameter("at", now.minusDays(31)).setParameter("userId", userId).setParameter("helperId", helperId).executeUpdate()
    }

    private fun helpersOf(userId: Long): List<Long> = transactionTemplate.execute {
        entityManager.createQuery("SELECT h.helper.id FROM WakeHelper h WHERE h.user.id = :userId", Long::class.javaObjectType)
            .setParameter("userId", userId).resultList
    }!!
}
