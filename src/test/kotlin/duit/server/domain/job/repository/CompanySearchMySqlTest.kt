package duit.server.domain.job.repository

import duit.server.domain.job.entity.Company
import duit.server.support.IntegrationTestSupport
import duit.server.support.RequiresDocker
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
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

/**
 * 회사 찾기는 회사별 공고 수를 GROUP BY 로 세고, 이름 일치 정도(CASE)로 정렬한다.
 * MySQL 8 기본 sql_mode(ONLY_FULL_GROUP_BY)에서도 그대로 도는지 실제 MySQL 에서 본다.
 */
@RequiresDocker
@Testcontainers
@DisplayName("회사 찾기 (MySQL)")
class CompanySearchMySqlTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var companyQueryRepository: CompanyQueryRepository

    private lateinit var hospital: Company
    private lateinit var clinic: Company

    @BeforeEach
    fun setUpCompanies() {
        hospital = TestFixtures.company(corpNm = "MySQL 한빛병원").also(entityManager::persist)
        clinic = TestFixtures.company(corpNm = "MySQL한빛 의원").also(entityManager::persist)
        repeat(2) { posting(hospital) }
        posting(clinic, expiresAt = LocalDateTime.now().minusDays(1))
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `키워드 검색은 이름 일치 정도와 진행 중 공고 수로 정렬한다`() {
        val page = companyQueryRepository.searchCompanies("mysql한빛 의원", PageRequest.of(0, 10))

        assertThat(page.content.map { it.company.corpNm }).containsExactly("MySQL한빛 의원")
        assertThat(page.totalElements).isEqualTo(1)

        val both = companyQueryRepository.searchCompanies("MySQL 한빛", PageRequest.of(0, 10))
        assertThat(both.content.map { it.company.corpNm to it.activeJobPostingCount })
            .containsExactly("MySQL 한빛병원" to 2L, "MySQL한빛 의원" to 0L)
    }

    @Test
    fun `이름과 키워드의 공백은 종류(줄바꿈 없는 공백, 전각 공백, 탭)와 상관없이 똑같이 무시한다`() {
        val spaced = TestFixtures.company(corpNm = "MySQL\u00A0다온\u3000재활\t병원").also(entityManager::persist)
        entityManager.flush()
        entityManager.clear()

        assertThat(companyQueryRepository.searchCompanies("mysql 다온재활 병원", PageRequest.of(0, 10)).content.map { it.company.id })
            .containsExactly(spaced.id)
        assertThat(companyQueryRepository.searchCompanies("MySQL\u3000한빛병원", PageRequest.of(0, 10)).content.map { it.company.id })
            .containsExactly(hospital.id)
    }

    @Test
    fun `키워드가 없으면 진행 중 공고가 있는 회사만 센다`() {
        val page = companyQueryRepository.searchCompanies(null, PageRequest.of(0, 10))

        assertThat(page.content.map { it.company.id }).contains(hospital.id).doesNotContain(clinic.id)
        assertThat(companyQueryRepository.countActiveJobPostings(listOf(hospital.id!!, clinic.id!!)))
            .isEqualTo(mapOf(hospital.id to 2L))
    }

    private fun posting(company: Company, expiresAt: LocalDateTime = LocalDateTime.now().plusDays(10)) {
        TestFixtures.jobPosting(title = "MySQL 회사찾기 공고", expiresAt = expiresAt).also {
            it.changeCompany(entityManager.merge(company))
            entityManager.persist(it)
        }
    }

    companion object {
        @Container
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.0")

        @DynamicPropertySource
        @JvmStatic
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", mysql::getJdbcUrl)
            registry.add("spring.datasource.username", mysql::getUsername)
            registry.add("spring.datasource.password", mysql::getPassword)
            registry.add("spring.datasource.driver-class-name") { mysql.driverClassName }
            registry.add("spring.jpa.properties.hibernate.dialect") { "org.hibernate.dialect.MySQLDialect" }
        }
    }
}
