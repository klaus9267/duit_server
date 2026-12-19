package duit.server.domain.common.quota

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

interface ExternalApiDailyUsageRepository : JpaRepository<ExternalApiDailyUsage, Long> {

    fun findByApiAndUsageDate(api: ExternalApi, usageDate: LocalDate): ExternalApiDailyUsage?

    fun findAllByUsageDate(usageDate: LocalDate): List<ExternalApiDailyUsage>

    /**
     * 한도 안이면 한 건을 예약한다. 조건부 UPDATE 한 문장이라 두 서버가 함께 불러도 한도를 넘지 않는다.
     * @return 예약했으면 1
     */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE ExternalApiDailyUsage u SET u.callCount = u.callCount + 1 " +
            "WHERE u.api = :api AND u.usageDate = :date AND u.callCount < :budget " +
            "AND (u.blockedUntil IS NULL OR u.blockedUntil <= :now)"
    )
    fun reserve(
        @Param("api") api: ExternalApi,
        @Param("date") date: LocalDate,
        @Param("budget") budget: Int,
        @Param("now") now: LocalDateTime,
    ): Int

    @Modifying(clearAutomatically = true)
    @Query("UPDATE ExternalApiDailyUsage u SET u.blockedUntil = :until WHERE u.api = :api AND u.usageDate = :date")
    fun block(@Param("api") api: ExternalApi, @Param("date") date: LocalDate, @Param("until") until: LocalDateTime): Int
}
