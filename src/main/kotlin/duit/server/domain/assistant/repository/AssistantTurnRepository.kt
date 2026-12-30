package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantTurn
import duit.server.domain.assistant.entity.AssistantTurnStatus
import org.springframework.data.domain.Limit
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/**
 * 모든 조회는 사용자 ID 조건으로 시작한다. ID 하나만으로 차례를 찾는 메서드는 두지 않는다 (다른 사용자의 차례를 읽을 길을 만들지 않는다).
 */
interface AssistantTurnRepository : JpaRepository<AssistantTurn, Long> {

    @Query("SELECT t FROM AssistantTurn t WHERE t.user.id = :userId AND t.id = :turnId")
    fun findOwned(@Param("userId") userId: Long, @Param("turnId") turnId: Long): AssistantTurn?

    @Query("SELECT t FROM AssistantTurn t WHERE t.user.id = :userId AND t.clientMessageId = :clientMessageId")
    fun findByClientMessageId(@Param("userId") userId: Long, @Param("clientMessageId") clientMessageId: String): AssistantTurn?

    /** 아직 요약에 접히지 않은 차례의 크기 (본문은 읽지 않는다) */
    @Query(
        "SELECT new duit.server.domain.assistant.repository.TurnSize(t.id, t.status, t.tokenEstimate) FROM AssistantTurn t " +
            "WHERE t.user.id = :userId AND t.id > :afterTurnId ORDER BY t.id"
    )
    fun findSizesAfter(@Param("userId") userId: Long, @Param("afterTurnId") afterTurnId: Long): List<TurnSize>

    @Query("SELECT t FROM AssistantTurn t WHERE t.user.id = :userId AND t.id IN :turnIds ORDER BY t.id")
    fun findOwnedIn(@Param("userId") userId: Long, @Param("turnIds") turnIds: Collection<Long>): List<AssistantTurn>

    /** 차례의 상태와 화면 조각만 (위젯 입력을 받거나 설명할 때. 모델 메시지는 읽지 않는다) */
    @Query(
        "SELECT new duit.server.domain.assistant.repository.TurnPartsView(t.id, t.status, t.partsJson, t.userText) FROM AssistantTurn t " +
            "WHERE t.user.id = :userId AND t.id IN :turnIds"
    )
    fun findPartsViews(@Param("userId") userId: Long, @Param("turnIds") turnIds: Collection<Long>): List<TurnPartsView>

    /** 최신 차례부터 (기록 화면). [beforeTurnId] 가 있으면 그보다 앞선 차례만 */
    @Query(
        "SELECT t FROM AssistantTurn t WHERE t.user.id = :userId AND (:beforeTurnId IS NULL OR t.id < :beforeTurnId) " +
            "ORDER BY t.id DESC"
    )
    fun findHistory(@Param("userId") userId: Long, @Param("beforeTurnId") beforeTurnId: Long?, pageable: Pageable): List<AssistantTurn>

    /** 지난 대화에서 말을 찾는다 (비서의 search_conversation 도구). 근무표를 보고 한 답은 찾지 않는다 */
    @Query(
        "SELECT t FROM AssistantTurn t WHERE t.user.id = :userId AND t.status = :status AND t.readsDuties = false " +
            "AND (LOWER(t.userText) LIKE :pattern OR LOWER(t.partsJson) LIKE :pattern) ORDER BY t.id DESC"
    )
    fun searchOwned(
        @Param("userId") userId: Long,
        @Param("pattern") pattern: String,
        @Param("status") status: AssistantTurnStatus,
        pageable: Pageable,
    ): List<AssistantTurn>

    /** [since] 뒤에 근무표를 보고 한 답 가운데 가장 최근 것. 아무것도 보여 주지 못하고 실패한 차례는 뺀다 */
    @Query(
        "SELECT new duit.server.domain.assistant.repository.TurnPartsView(t.id, t.status, t.partsJson, t.userText) FROM AssistantTurn t " +
            "WHERE t.user.id = :userId AND t.readsDuties = true AND t.completedAt >= :since AND t.messagesJson IS NOT NULL ORDER BY t.id DESC"
    )
    fun findLastFromDuties(@Param("userId") userId: Long, @Param("since") since: LocalDateTime, limit: Limit): List<TurnPartsView>

    /** 지금 답하는 중인 차례. 멈춰 둔 질문에 이어서 답할 때는 가장 최근 차례가 아닐 수 있다 */
    @Query(
        "SELECT t.id FROM AssistantTurn t WHERE t.user.id = :userId " +
            "AND t.status = duit.server.domain.assistant.entity.AssistantTurnStatus.RUNNING ORDER BY t.id DESC"
    )
    fun findRunningIds(@Param("userId") userId: Long, limit: Limit): List<Long>

    /** 서버가 죽어 RUNNING 으로 남은 이 사용자의 차례를 끝낸다 (잠금을 잡은 직후, 새 차례를 만들기 전) */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantTurn t SET t.status = duit.server.domain.assistant.entity.AssistantTurnStatus.INTERRUPTED, " +
            "t.errorCode = 'INTERRUPTED', t.completedAt = :now " +
            "WHERE t.user.id = :userId AND t.status = duit.server.domain.assistant.entity.AssistantTurnStatus.RUNNING"
    )
    fun interruptRunning(@Param("userId") userId: Long, @Param("now") now: LocalDateTime): Int

    /** 오래된 차례부터 번호만 */
    @Query("SELECT t.id FROM AssistantTurn t WHERE t.user.id = :userId AND t.id <= :throughTurnId ORDER BY t.id")
    fun findIdsThrough(@Param("userId") userId: Long, @Param("throughTurnId") throughTurnId: Long, limit: Limit): List<Long>

    /** 차례를 지운다. 그 차례의 위젯 입력은 DB 외래키가 함께 지운다 */
    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM AssistantTurn t WHERE t.user.id = :userId AND t.id IN :turnIds")
    fun deleteOwnedIn(@Param("userId") userId: Long, @Param("turnIds") turnIds: Collection<Long>): Int

    @Query("SELECT COUNT(t) FROM AssistantTurn t WHERE t.user.id = :userId")
    fun countOwned(@Param("userId") userId: Long): Long

    /** 가장 최근 차례의 번호와 상태 (본문은 읽지 않는다) */
    @Query(
        "SELECT new duit.server.domain.assistant.repository.TurnSize(t.id, t.status, t.tokenEstimate) FROM AssistantTurn t " +
            "WHERE t.user.id = :userId ORDER BY t.id DESC"
    )
    fun findLatestSizes(@Param("userId") userId: Long, pageable: Pageable): List<TurnSize>
}

data class TurnSize(
    val id: Long,
    val status: AssistantTurnStatus,
    val tokenEstimate: Int,
)

data class TurnPartsView(
    val id: Long,
    val status: AssistantTurnStatus,
    val partsJson: String?,
    val userText: String,
)
