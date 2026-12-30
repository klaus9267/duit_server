package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantWidgetInput
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

/** 모든 조회는 사용자 ID 조건으로 시작한다 (다른 사용자의 위젯 입력을 읽거나 고칠 길을 만들지 않는다) */
interface AssistantWidgetInputRepository : JpaRepository<AssistantWidgetInput, Long> {

    /** 고치려고 읽는다. 두 기기가 동시에 고쳐도 revision 이 하나씩 오르게 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
        "SELECT w FROM AssistantWidgetInput w " +
            "WHERE w.user.id = :userId AND w.turn.id = :turnId AND w.widgetId = :widgetId"
    )
    fun findForUpdate(
        @Param("userId") userId: Long,
        @Param("turnId") turnId: Long,
        @Param("widgetId") widgetId: String,
    ): AssistantWidgetInput?

    /** 기록 화면의 차례들에 넣은 값 */
    @Query(
        "SELECT new duit.server.domain.assistant.repository.WidgetInputRow(w.id, w.turn.id, w.widgetId, w.inputsJson, w.revision, w.reportedRevision, w.updatedAt) " +
            "FROM AssistantWidgetInput w WHERE w.user.id = :userId AND w.turn.id IN :turnIds"
    )
    fun findRowsForTurns(@Param("userId") userId: Long, @Param("turnIds") turnIds: Collection<Long>): List<WidgetInputRow>

    /** 비서에게 아직 알리지 않은 값 (최근에 고친 것부터). 근무표를 보고 만든 위젯의 값은 다음 질문에 붙이지 않는다 */
    @Query(
        "SELECT new duit.server.domain.assistant.repository.WidgetInputRow(w.id, w.turn.id, w.widgetId, w.inputsJson, w.revision, w.reportedRevision, w.updatedAt) " +
            "FROM AssistantWidgetInput w WHERE w.user.id = :userId AND w.revision > w.reportedRevision AND w.turn.readsDuties = false " +
            "ORDER BY w.updatedAt DESC, w.id DESC"
    )
    fun findUnreported(@Param("userId") userId: Long, pageable: Pageable): List<WidgetInputRow>

    /** 비서에게 [revision] 까지 알렸다. 그 사이 더 앞선 값을 알렸다고 되돌리지 않는다 */
    @Modifying
    @Query(
        "UPDATE AssistantWidgetInput w SET w.reportedRevision = :revision " +
            "WHERE w.id = :id AND w.user.id = :userId AND w.reportedRevision < :revision"
    )
    fun markReported(@Param("userId") userId: Long, @Param("id") id: Long, @Param("revision") revision: Int): Int
}

/** 위젯 입력 한 행 (차례 본문은 읽지 않는다) */
data class WidgetInputRow(
    val id: Long,
    val turnId: Long,
    val widgetId: String,
    val inputsJson: String,
    val revision: Int,
    val reportedRevision: Int,
    val updatedAt: java.time.LocalDateTime,
)
