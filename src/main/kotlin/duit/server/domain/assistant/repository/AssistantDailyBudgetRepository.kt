package duit.server.domain.assistant.repository

import duit.server.domain.assistant.entity.AssistantDailyBudget
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface AssistantDailyBudgetRepository : JpaRepository<AssistantDailyBudget, LocalDate> {

    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE AssistantDailyBudget b SET b.messageCount = b.messageCount + :messages, b.modelCalls = b.modelCalls + :modelCalls, " +
            "b.costMicros = b.costMicros + :costMicros, b.promptTokens = b.promptTokens + :promptTokens, " +
            "b.cachedTokens = b.cachedTokens + :cachedTokens, b.completionTokens = b.completionTokens + :completionTokens " +
            "WHERE b.usageDate = :date"
    )
    fun addUsage(
        @Param("date") date: LocalDate,
        @Param("messages") messages: Int,
        @Param("modelCalls") modelCalls: Int,
        @Param("costMicros") costMicros: Long,
        @Param("promptTokens") promptTokens: Long,
        @Param("cachedTokens") cachedTokens: Long,
        @Param("completionTokens") completionTokens: Long,
    ): Int

    @Query("SELECT COALESCE(SUM(b.costMicros), 0) FROM AssistantDailyBudget b WHERE b.usageDate BETWEEN :from AND :to")
    fun sumCostMicros(@Param("from") from: LocalDate, @Param("to") to: LocalDate): Long

    @Query("SELECT b FROM AssistantDailyBudget b WHERE b.usageDate BETWEEN :from AND :to ORDER BY b.usageDate")
    fun findBetween(@Param("from") from: LocalDate, @Param("to") to: LocalDate): List<AssistantDailyBudget>
}
