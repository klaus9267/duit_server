package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantDailyUsage
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface AssistantDailyUsageRepository : JpaRepository<AssistantDailyUsage, Long> {

    @Query("SELECT u FROM AssistantDailyUsage u WHERE u.user.id = :userId AND u.usageDate = :date")
    fun findOwned(@Param("userId") userId: Long, @Param("date") date: LocalDate): AssistantDailyUsage?

    /**
     * 질문 수와 비용이 한도 안이면 질문 한 건을 예약한다. 조건부 UPDATE 한 문장이라 동시에 보내도 한도를 넘지 않는다.
     * @return 예약했으면 1
     */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantDailyUsage u SET u.messageCount = u.messageCount + 1 " +
            "WHERE u.user.id = :userId AND u.usageDate = :date AND u.messageCount < :messageLimit AND u.costMicros < :costLimitMicros"
    )
    fun reserveMessage(
        @Param("userId") userId: Long,
        @Param("date") date: LocalDate,
        @Param("messageLimit") messageLimit: Int,
        @Param("costLimitMicros") costLimitMicros: Long,
    ): Int

    /** 모델이 아무것도 만들기 전에 실패한 질문은 세지 않는다 */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantDailyUsage u SET u.messageCount = u.messageCount - 1 " +
            "WHERE u.user.id = :userId AND u.usageDate = :date AND u.messageCount > 0"
    )
    fun refundMessage(@Param("userId") userId: Long, @Param("date") date: LocalDate): Int

    /** 답을 주지 못한 질문을 뺀다. 하루 [max] 번까지만 뺀다. @return 뺐으면 1 */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantDailyUsage u SET u.messageCount = u.messageCount - 1, u.uncountedCount = u.uncountedCount + 1 " +
            "WHERE u.user.id = :userId AND u.usageDate = :date AND u.messageCount > 0 AND u.uncountedCount < :max"
    )
    fun leaveUncounted(@Param("userId") userId: Long, @Param("date") date: LocalDate, @Param("max") max: Int): Int

    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantDailyUsage u SET u.costMicros = u.costMicros + :costMicros, " +
            "u.promptTokens = u.promptTokens + :promptTokens, u.completionTokens = u.completionTokens + :completionTokens " +
            "WHERE u.user.id = :userId AND u.usageDate = :date"
    )
    fun addUsage(
        @Param("userId") userId: Long,
        @Param("date") date: LocalDate,
        @Param("costMicros") costMicros: Long,
        @Param("promptTokens") promptTokens: Long,
        @Param("completionTokens") completionTokens: Long,
    ): Int
}
