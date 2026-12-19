package duit.server.migration

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.VolunteerFeedParam
import duit.server.domain.volunteer.dto.VolunteerSort
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentBatchRequest
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentRequest
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.repository.VolunteerOrganizationRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.service.VolunteerAdminService
import duit.server.domain.volunteer.service.VolunteerEnrichmentService
import duit.server.domain.volunteer.service.VolunteerNotificationService
import duit.server.domain.volunteer.service.VolunteerQueryService
import duit.server.domain.volunteer.service.VolunteerSyncWriter
import duit.server.domain.volunteer.support.VolunteerFixtures.TODAY
import duit.server.domain.volunteer.support.VolunteerFixtures.detail
import duit.server.domain.volunteer.support.VolunteerFixtures.v1365
import duit.server.domain.volunteer.support.VolunteerFixtures.vms
import duit.server.support.IntegrationTestSupport
import duit.server.support.RequiresDocker
import jakarta.persistence.Column
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Table
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 운영 스키마(V12, 운영 DB 에서 뜬 DDL) 위에 V13 부터 마지막 마이그레이션까지 Flyway 로 올리고, 엔티티를 운영처럼 `ddl-auto: validate` 로 검증한다.
 * 컨텍스트가 뜨면 검증을 통과한 것이다. 이어서 봉사 피드의 쿼리(QueryDSL·JPQL 일괄 수정)를 MySQL 에서 돌린다.
 */
@RequiresDocker
@Testcontainers
@DisplayName("봉사 피드 (MySQL) — V15 마이그레이션, 엔티티 검증, 쿼리")
class VolunteerFeedMigrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: VolunteerSyncWriter

    @Autowired
    private lateinit var queryService: VolunteerQueryService

    @Autowired
    private lateinit var notifications: VolunteerNotificationService

    @Autowired
    private lateinit var enrichments: VolunteerEnrichmentService

    @Autowired
    private lateinit var adminService: VolunteerAdminService

    @Autowired
    private lateinit var postingRepository: VolunteerPostingRepository

    @Autowired
    private lateinit var organizationRepository: VolunteerOrganizationRepository

    private val now: LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)

    @Test
    fun `V15 위에서 수집·피드·상세·알림·AI 정리·운영 쿼리가 돈다`() {
        writer.applyListings(
            listOf(
                v1365("1", recruitEnd = TODAY.plusDays(10)),
                v1365("2", title = "독거 어르신 방문 간호 봉사", organization = "행복간호봉사회", recruitEnd = TODAY.plusDays(3)),
                v1365("3", title = "외래 접수 안내 봉사", organization = "부산테스트의료원", region = WorkRegion.BUSAN, sigungu = "서구"),
            ),
            now,
        )
        writer.applyListings(listOf(vms("500")), now)
        val meal = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "1")!!
        writer.applyDetail(meal.id!!, VolunteerDetailResult.Found(detail(weekdays = null)), now)
        val visit = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "2")!!
        writer.applyDetail(visit.id!!, VolunteerDetailResult.Found(detail(organization = "행복간호봉사회", requirements = "간호사 면허 소지자", latitude = 37.50, longitude = 127.00, recruitEnd = TODAY.plusDays(3))), now)
        entityManager.flush()
        entityManager.clear()
        val mealProgramId = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "1")!!.program.id!!

        assertThat(queryService.getFeed(VolunteerFeedParam()).content).hasSize(3)
        assertThat(queryService.getFeed(VolunteerFeedParam(eligibility = VolunteerEligibility.NURSING_STUDENT)).content).hasSize(2)
        val activityDay = TODAY.plusDays(14)
        assertThat(
            queryService.getFeed(VolunteerFeedParam(weekdays = listOf(activityDay.dayOfWeek), timeSlots = listOf(TimeSlot.MORNING))).content.map { it.id }
        ).contains(mealProgramId)
        assertThat(queryService.getFeed(VolunteerFeedParam(weekdays = listOf(activityDay.dayOfWeek.plus(1)))).content.map { it.id })
            .doesNotContain(mealProgramId)
        assertThat(queryService.getFeed(VolunteerFeedParam(dates = listOf(activityDay), keyword = "식사")).content.map { it.id })
            .containsExactly(mealProgramId)
        assertThat(queryService.getFeed(VolunteerFeedParam(regions = listOf(WorkRegion.SEOUL), sigungu = "종로구")).content).isNotEmpty()
        assertThat(queryService.getFeed(VolunteerFeedParam(sort = VolunteerSort.LATEST, size = 1)).pageInfo.hasNext).isTrue()
        assertThat(queryService.getFeed(VolunteerFeedParam(sort = VolunteerSort.DISTANCE, latitude = 37.58, longitude = 127.0)).content).hasSize(2)

        val detail = queryService.getDetail(mealProgramId)
        assertThat(detail.sessions).hasSize(2)
        assertThat(organizationRepository.search("테스트대", "테스트대", PageRequest.of(0, 5)).single().openProgramCount).isEqualTo(1)

        val contentKey = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "1")!!.contentKey!!
        assertThat(enrichments.pending("volunteer-v1", 10).map { it.contentKey }).contains(contentKey)
        val saved = enrichments.save(
            VolunteerEnrichmentBatchRequest(listOf(VolunteerEnrichmentRequest(contentKey = contentKey, promptVersion = "volunteer-v1", summary = "요약", details = "정리"))),
            now,
        )
        assertThat(saved.saved).isEqualTo(1)
        assertThat(enrichments.deleteOrphans(now.plusDays(1))).isZero()

        // 상세를 아직 못 읽은 공고(VMS 회차, 부산)가 있는 카드는 분류가 정해질 때까지 기다린다
        val result = notifications.notifyOpenedPrograms(now)
        assertThat(result.alerted).isEqualTo(1)
        assertThat(result.waiting).isEqualTo(2)
        assertThat(notifications.remindClosingBookmarks(TODAY, now)).isZero()
        assertThat(writer.refreshStatuses(now.plusDays(4))).isEqualTo(1)
        // 방문 간호(2)는 위에서 마감했다. 남은 모집 중 1·3 중 3 이 목록에서 빠졌다
        assertThat(writer.closeMissing(VolunteerSource.V1365, setOf("1"), now).closed).isEqualTo(1)

        val busanProgramId = postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "3")!!.program.id!!
        entityManager.flush()
        entityManager.clear()
        assertThat(adminService.merge(busanProgramId, mealProgramId).openSessionCount).isEqualTo(2)
        assertThat(queryService.getDetail(mealProgramId).sessions).hasSize(3)
        assertThat(adminService.syncStatus().listedPrograms).isEqualTo(1)
    }

    @Test
    fun `모든 enum 컬럼이 MySQL 에서 가장 긴 enum 이름을 받는다`() {
        val columns = entityManager.metamodel.entities.flatMap { entity ->
            val table = entity.javaType.getAnnotation(Table::class.java)?.name ?: return@flatMap emptyList()
            entity.javaType.declaredFields
                .filter { it.getAnnotation(Enumerated::class.java)?.value == EnumType.STRING }
                .mapNotNull { field ->
                    val column = field.getAnnotation(Column::class.java)?.name?.takeIf(String::isNotEmpty) ?: snakeCase(field.name)
                    val longest = field.type.enumConstants.maxOf { (it as Enum<*>).name.length }
                    val length = (
                        entityManager.createNativeQuery(
                            "SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS " +
                                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = :table AND COLUMN_NAME = :column"
                        ).setParameter("table", table).setParameter("column", column).resultList.singleOrNull() as Number?
                        )?.toInt()
                    Triple("$table.$column", length, longest)
                }
        }

        assertThat(columns.map { it.first })
            .contains("alarms.type", "subscriptions.eligibility", "volunteer_programs.category", "volunteer_postings.source", "external_api_daily_usages.api")
        assertThat(columns.filter { (_, length, longest) -> length == null || length < longest }).isEmpty()
    }

    private fun snakeCase(name: String) = name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

    companion object {
        @Container
        @JvmStatic
        val mysql: MySQLContainer<*> = MySQLContainer("mysql:8.0").withInitScript("db/baseline/mysql-schema-v12.sql")

        @DynamicPropertySource
        @JvmStatic
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", mysql::getJdbcUrl)
            registry.add("spring.datasource.username", mysql::getUsername)
            registry.add("spring.datasource.password", mysql::getPassword)
            registry.add("spring.datasource.driver-class-name") { mysql.driverClassName }
            registry.add("spring.jpa.properties.hibernate.dialect") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "validate" }
            registry.add("spring.flyway.enabled") { "true" }
            registry.add("spring.flyway.locations") { "classpath:db/migration" }
            registry.add("spring.flyway.baseline-on-migrate") { "true" }
            registry.add("spring.flyway.baseline-version") { "12" }
        }
    }
}
