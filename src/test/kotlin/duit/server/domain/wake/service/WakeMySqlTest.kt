package duit.server.domain.wake.service

import duit.server.application.security.DeviceSession
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.wake.repository.WakeHelperRepository
import duit.server.support.MySqlIntegrationTestSupport
import duit.server.support.WakeClient
import duit.server.support.WakeClient.Alarm
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("맡긴 알람과 깨워 줄 사람 - MySQL 에서 겹치는 요청")
class WakeMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var wakeWatcher: WakeWatcher

    @Autowired
    private lateinit var wakeReminderService: WakeReminderService

    @Autowired
    private lateinit var wakeHelperService: WakeHelperService

    @Autowired
    private lateinit var wakeCleanupService: WakeCleanupService

    @Autowired
    private lateinit var wakeAlarmRepository: WakeAlarmRepository

    @Autowired
    private lateinit var wakeHelperRepository: WakeHelperRepository

    private val wake by lazy { WakeClient(objectMapper, entityManager, transactionTemplate, ::call, ::callFrom) }
    private val now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS)
    private val today = now.toLocalDate()

    @Test
    fun `한 폰이 알람을 잇따라 맡겨도 모두 받고 마지막 것만 남는다`() {
        val harin = createUser("하린")
        val phone = createDevice(harin)

        val answers = concurrently(4) { index ->
            wake.handOver(harin, phone, *(0L..5L).map { Alarm(today.plusDays(it), now.plusDays(it).plusHours(1L + index)) }.toTypedArray())
                .andExpect(status().isNoContent)
        }

        answers.forEach { it.getOrThrow() }
        val hours = wakeAlarmRepository.findAllByUser(harin).map { ChronoUnit.HOURS.between(now, it.ringsAt) % 24 }
        assertThat(hours).hasSize(6)
        assertThat(hours.toSet()).hasSize(1)
    }

    @Test
    fun `여러 사람이 처음으로 한꺼번에 맡기고 그사이 지난 알람을 지워도 서로 막지 않는다`() {
        val people = List(6) { createUser() }.map { it to createDevice(it) }
        val (old, oldPhone) = createUser().let { it to createDevice(it) }
        wake.handOver(old, oldPhone, Alarm(today, now.plusHours(1)))
        wake.moveAlarm(old, today, now.minusDays(2))

        val answers = concurrently(people.size + 1) { index ->
            if (index == people.size) wakeCleanupService.deleteOld(now)
            else people[index].let { (userId, phone) ->
                wake.handOver(userId, phone, *(0L..30L).map { Alarm(today.plusDays(it), now.plusDays(it).plusHours(1)) }.toTypedArray())
                    .andExpect(status().isNoContent)
            }
        }

        answers.forEach { it.getOrThrow() }
        assertThat(people.map { (userId, _) -> wakeAlarmRepository.findAllByUser(userId).size }).containsOnly(31)
        assertThat(wakeAlarmRepository.findAllByUser(old)).isEmpty()
    }

    @Test
    fun `서버 두 대가 함께 살펴도 한 번만 알린다`() {
        val sleepers = List(3) { oversleep(helper = createUser("도와주는 사람")) }

        val answers = concurrently(4) { wakeWatcher.check(wakeWatcher.findUnanswered(now), now) }

        answers.forEach { it.getOrThrow() }
        assertThat(sleepers.map { alertsTo(it.helper) }).containsOnly(listOf(AlarmType.WAKE_NO_ANSWER))
    }

    @Test
    fun `살피는 사이에 답하면 답이 없다고 알린 사람에게만 일어났다고 알린다`() {
        val sleepers = List(4) { oversleep(helper = createUser("도와주는 사람")) }

        val answers = concurrently(sleepers.size + 2) { index ->
            sleepers.getOrNull(index)?.run { wake.answer(userId, phone, today).andExpect(status().isNoContent) }
                ?: wakeWatcher.check(wakeWatcher.findUnanswered(now), now)
        }

        answers.forEach { it.getOrThrow() }
        assertThat(sleepers.map { alertsTo(it.helper) })
            .allSatisfy { assertThat(it).isIn(emptyList<AlarmType>(), listOf(AlarmType.WAKE_NO_ANSWER, AlarmType.WAKE_ANSWERED)) }
    }

    @Test
    fun `한 사람이 여럿에게 한꺼번에 부탁해도 한 사람에게만 부탁한 것이 된다`() {
        val harin = createUser("하린")
        val friends = List(4) { createUser() }
        val friendIds = friends.map { createFriendship(harin, it).first }

        concurrently(friends.size) { wake.ask(harin, friendId = friendIds[it]).andExpect(status().isOk) }.forEach { it.getOrThrow() }

        assertThat(friends.sumOf { wake.requests(it).size() }).isEqualTo(1)
    }

    @Test
    fun `여럿이 서로에게 한꺼번에 부탁해도 모두 된다`() {
        val people = List(4) { createUser() }
        val pairs = people.indices.map { index -> people[index] to people[(index + 1) % people.size] }
        val friendIds = pairs.map { (userId, otherId) -> createFriendship(userId, otherId).first }

        concurrently(pairs.size) { wake.ask(pairs[it].first, friendId = friendIds[it]).andExpect(status().isOk) }.forEach { it.getOrThrow() }

        assertThat(people.map { wake.requests(it).size() }).containsOnly(1)
    }

    @Test
    fun `여럿이 한꺼번에 깨워도 한 번만 울린다`() {
        val sleeper = oversleep(helper = createUser())
        val alarmId = wakeAlarmRepository.findAllByUser(sleeper.userId).single().id!!

        val updated = concurrently(4) {
            transactionTemplate.execute { wakeAlarmRepository.updateNudgedAt(alarmId, now, before = now.minusMinutes(1)) }!!
        }

        assertThat(updated.sumOf { it.getOrThrow() }).isEqualTo(1)
    }

    @Test
    fun `저녁에 바뀐 근무를 모르는 폰을 두 서버가 함께 찾아도 한 번만 알린다`() {
        val harin = createUser("하린")
        val phone = createDevice(harin)
        wake.handOver(harin, phone).andExpect(status().isNoContent)
        val tomorrow = today.plusDays(1)
        val day = mapOf("key" to tomorrow, "changedAt" to 1, "value" to mapOf("typeId" to "D"))
        val skipped = mapOf("key" to tomorrow, "changedAt" to 1, "value" to mapOf("skipsNap" to true))
        val body = mapOf("sentAt" to System.currentTimeMillis(), "changes" to mapOf("dutyDays" to listOf(day), "wakeAlarmDays" to listOf(skipped)))
        callFrom(createDevice(harin, platform = DevicePlatform.IPAD), POST, "/api/v1/sync", harin, body).andExpect(status().isOk)
        assertThat(wake.alarms(harin, phone)["phone"]["upToDate"].booleanValue()).isFalse()

        wakeReminderService.remindUnconfirmed(today.atTime(20, 0))
        concurrently(4) { wakeReminderService.remindUnconfirmed(today.atTime(20, 10)) }.forEach { it.getOrThrow() }

        assertThat(messagesTo(harin).map { it.type }).containsExactly(AlarmType.WAKE_ALARM_UNCONFIRMED)
    }

    @Test
    fun `깨워 주기로 한 사람이 탈퇴하거나 친구를 끊은 것을 두 서버가 함께 찾아도 한 번만 알린다`() {
        val helpers = List(4) { createUser("도와주는 사람") }
        val sleepers = helpers.map(::oversleep)
        helpers.take(2).forEach { call(DELETE, "/api/v1/users", it).andExpect(status().isNoContent) }
        helpers.drop(2).forEach { helper ->
            val friendId = call(GET, "/api/v1/friends", helper).json().single()["id"].longValue()
            call(DELETE, "/api/v1/friends/$friendId", helper).andExpect(status().isNoContent)
        }

        concurrently(4) { wakeHelperService.endLost() }.forEach { it.getOrThrow() }

        assertThat(sleepers.map { messagesTo(it.userId).map { notice -> notice.type } })
            .containsOnly(listOf(AlarmType.WAKE_HELP_ACCEPTED, AlarmType.WAKE_HELP_ENDED))
        assertThat(wakeHelperRepository.findAll().filter { it.user.id in sleepers.map(Sleeper::userId) }).isEmpty()
    }

    private class Sleeper(val userId: Long, val phone: DeviceSession, val helper: Long)

    /** 오늘 일하는데 10분 전 알람에 답이 없고, [helper] 가 깨워 주기로 한 사람 */
    private fun oversleep(helper: Long, dutyDate: LocalDate = today): Sleeper {
        val userId = createUser("하린")
        val phone = createDevice(userId)
        createDuties(userId, dutyDate to "D")
        wake.ask(userId, friendId = createFriendship(userId, helper).first).andExpect(status().isOk)
        wake.accept(helper).andExpect(status().isNoContent)
        wake.handOver(userId, phone, Alarm(dutyDate, now.plusHours(1))).andExpect(status().isNoContent)
        wake.moveAlarm(userId, dutyDate, now.minusMinutes(10))
        return Sleeper(userId, phone, helper)
    }

    private fun alertsTo(userId: Long): List<AlarmType> = messagesTo(userId).map { it.type }.filter { it != AlarmType.WAKE_HELP_REQUEST }
}
