package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantAction
import duit.server.domain.assistant.entity.AssistantActionStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface AssistantActionRepository : JpaRepository<AssistantAction, String> {

    @Query("SELECT a FROM AssistantAction a WHERE a.user.id = :userId AND a.id = :actionId")
    fun findOwned(@Param("userId") userId: Long, @Param("actionId") actionId: String): AssistantAction?

    /**
     * 기다리는 할 일을 끝난 상태로 바꾼다. 두 번 눌러도 한 번만 바뀐다.
     * @return 바꿨으면 1
     */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantAction a SET a.status = :status, a.resultMessage = :message, a.completedAt = :now " +
            "WHERE a.user.id = :userId AND a.id = :actionId AND a.status = duit.server.domain.assistant.entity.AssistantActionStatus.PENDING"
    )
    fun completePending(
        @Param("userId") userId: Long,
        @Param("actionId") actionId: String,
        @Param("status") status: AssistantActionStatus,
        @Param("message") message: String?,
        @Param("now") now: LocalDateTime,
    ): Int

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM AssistantAction a WHERE a.user.id = :userId")
    fun deleteOwned(@Param("userId") userId: Long): Int

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM AssistantAction a WHERE a.expiresAt < :before")
    fun deleteExpiredBefore(@Param("before") before: LocalDateTime): Int
}
