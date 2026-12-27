package duit.server.support

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.application.security.DeviceSession
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.wake.entity.WakeAlarmKind
import jakarta.persistence.EntityManager
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime

/** 알람 테스트가 함께 쓰는 요청 */
class WakeClient(
    private val objectMapper: ObjectMapper,
    private val entityManager: EntityManager,
    private val transactionTemplate: TransactionTemplate,
    private val call: (HttpMethod, String, Long?, Any?) -> ResultActions,
    private val callFrom: (DeviceSession, HttpMethod, String, Long, Any?) -> ResultActions,
) {
    data class Alarm(val dutyDate: LocalDate, val ringsAt: LocalDateTime, val kind: WakeAlarmKind = WakeAlarmKind.WAKE)

    fun handOver(
        userId: Long,
        phone: DeviceSession,
        vararg alarms: Alarm,
        cursor: String? = null,
        check: Map<String, Any?>? = null,
        sentAt: LocalDateTime = LocalDateTime.now(),
    ): ResultActions = callFrom(
        phone, PUT, "/api/v1/wake/alarms", userId,
        mapOf(
            "cursor" to cursor,
            "sentAt" to sentAt.toEpochMillis(),
            "alarms" to alarms.map { mapOf("dutyDate" to it.dutyDate, "kind" to it.kind, "ringsAt" to it.ringsAt.toEpochMillis()) },
            "check" to check,
        ),
    )

    fun alarms(userId: Long, device: DeviceSession): JsonNode =
        callFrom(device, GET, "/api/v1/wake/alarms", userId, null).andExpect(status().isOk).json()

    /** @param ringsAt 답하는 알람의 시각. 적지 않으면 지금 맡긴 알람에 답한다 */
    fun answer(
        userId: Long,
        device: DeviceSession,
        dutyDate: LocalDate,
        kind: WakeAlarmKind = WakeAlarmKind.WAKE,
        awakeAt: LocalDateTime? = null,
        ringsAt: LocalDateTime? = null,
    ): ResultActions {
        val answered = ringsAt ?: findRingsAt(userId, dutyDate, kind) ?: LocalDateTime.now()
        return callFrom(
            device, POST, "/api/v1/wake/awake", userId,
            mapOf("dutyDate" to dutyDate, "kind" to kind, "ringsAt" to answered.toEpochMillis(), "awakeAt" to awakeAt?.toEpochMillis()),
        )
    }

    private fun findRingsAt(userId: Long, dutyDate: LocalDate, kind: WakeAlarmKind): LocalDateTime? = transactionTemplate.execute {
        entityManager
            .createQuery(
                "SELECT a.ringsAt FROM WakeAlarm a WHERE a.phone.userId = :userId AND a.dutyDate = :dutyDate AND a.kind = :kind",
                LocalDateTime::class.java,
            )
            .setParameter("userId", userId).setParameter("dutyDate", dutyDate).setParameter("kind", kind)
            .resultList.singleOrNull()
    }

    /** 맡긴 알람이 [ringsAt] 에 울린 것으로 바꾼다. 이미 지난 알람은 새로 맡길 수 없다 */
    fun moveAlarm(userId: Long, dutyDate: LocalDate, ringsAt: LocalDateTime, kind: WakeAlarmKind = WakeAlarmKind.WAKE) =
        transactionTemplate.executeWithoutResult {
            entityManager
                .createQuery("UPDATE WakeAlarm a SET a.ringsAt = :ringsAt WHERE a.phone.userId = :userId AND a.dutyDate = :dutyDate AND a.kind = :kind")
                .setParameter("ringsAt", ringsAt).setParameter("userId", userId).setParameter("dutyDate", dutyDate).setParameter("kind", kind)
                .executeUpdate()
        }

    /** 깨워 달라고 부탁한다 */
    fun ask(userId: Long, friendId: Long? = null, wardMemberId: Long? = null): ResultActions =
        call(PUT, "/api/v1/wake/helper", userId, mapOf("friendId" to friendId, "wardMemberId" to wardMemberId))

    fun release(userId: Long): ResultActions = call(DELETE, "/api/v1/wake/helper", userId, null)

    /** [userId] 가 부탁해 둔 사람. 없으면 null */
    fun helper(userId: Long): JsonNode? =
        call(GET, "/api/v1/wake/helper", userId, null).andExpect(status().isOk).json()["helper"].takeUnless { it.isNull }

    /** [helperId] 가 받은 부탁들 */
    fun requests(helperId: Long): JsonNode = call(GET, "/api/v1/wake/requests", helperId, null).andExpect(status().isOk).json()

    /** 하나뿐인 부탁을 받아 준다 */
    fun accept(helperId: Long): ResultActions = accept(helperId, requests(helperId).single()["id"].longValue())

    fun accept(helperId: Long, requestId: Long): ResultActions = call(POST, "/api/v1/wake/requests/$requestId/accept", helperId, null)

    /** 하나뿐인 부탁을 거절하거나 그만둔다 */
    fun decline(helperId: Long): ResultActions = decline(helperId, requests(helperId).single()["id"].longValue())

    fun decline(helperId: Long, requestId: Long): ResultActions = call(DELETE, "/api/v1/wake/requests/$requestId", helperId, null)

    fun mates(userId: Long, dutyDate: LocalDate): JsonNode =
        call(GET, "/api/v1/wake/mates?dutyDate=$dutyDate", userId, null).andExpect(status().isOk).json()

    fun nudge(userId: Long, dutyDate: LocalDate, friendId: Long? = null, wardMemberId: Long? = null): ResultActions =
        call(POST, "/api/v1/wake/mates/nudge", userId, mapOf("dutyDate" to dutyDate, "friendId" to friendId, "wardMemberId" to wardMemberId))

    private fun ResultActions.json(): JsonNode = objectMapper.readTree(andReturn().response.getContentAsString(Charsets.UTF_8))
}
