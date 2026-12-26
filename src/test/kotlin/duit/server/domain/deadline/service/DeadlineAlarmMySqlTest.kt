package duit.server.domain.deadline.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.common.lease.SchedulerLeaseRepository
import duit.server.domain.common.lease.SchedulerLeaseService
import duit.server.domain.deadline.entity.DeadlineAlarmRun
import duit.server.domain.deadline.repository.DeadlineAlarmRunRepository
import duit.server.domain.deadline.repository.DeadlineAlarmSettingsRepository
import duit.server.domain.deadline.support.CommittedDeadlineData
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.service.JobSyncWriter
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import duit.server.support.IntegrationTestSupport
import duit.server.support.RequiresDocker
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 마이그레이션한 스키마(운영과 같은 열·인덱스·외래키)와 InnoDB 에서 확인한다: 받을 사람을 고르는 날짜 계산, 두 서버가 함께 돌 때 한 번만 보내고
 * 한 번만 알아채는지, 설정을 겹쳐 저장해도 서로 막지 않는지. 커밋과 잠금을 봐야 해서 테스트 트랜잭션 없이 돌린다.
 */
@RequiresDocker
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("마감 알림 (MySQL)")
class DeadlineAlarmMySqlTest : IntegrationTestSupport() {

    @MockkBean
    private lateinit var pushSender: SubscriptionPushSender

    @Autowired
    private lateinit var service: DeadlineAlarmService

    @Autowired
    private lateinit var planner: DeadlineAlarmPlanner

    @Autowired
    private lateinit var writer: DeadlineAlarmWriter

    @Autowired
    private lateinit var leaseRepository: SchedulerLeaseRepository

    @Autowired
    private lateinit var discordService: DiscordService

    @Autowired
    private lateinit var jobSyncWriter: JobSyncWriter

    @Autowired
    private lateinit var alarmRepository: AlarmRepository

    @Autowired
    private lateinit var runRepository: DeadlineAlarmRunRepository

    @Autowired
    private lateinit var settingsRepository: DeadlineAlarmSettingsRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var data: CommittedDeadlineData
    private val pushes = Collections.synchronizedList(mutableListOf<SubscriptionPush>())
    private val today = LocalDate.now()

    @BeforeEach
    fun setUp() {
        data = CommittedDeadlineData(entityManager, transactionTemplate)
        pushes.clear()
        every { pushSender.sendAfterCommit(any()) } answers { pushes += firstArg<List<SubscriptionPush>>() }
    }

    @AfterEach
    fun tearDown() = data.deleteAll()

    private fun runAt(at: LocalDateTime) = service.sendDueSlots(DeadlineFixtures.clockAt(at))

    private fun alarmsOf(user: User): List<Alarm> = data.inTransaction { alarmRepository.findAll().filter { it.user.id == user.id } }

    private fun event(recruitmentEndAt: LocalDateTime? = null, recruitmentStartAt: LocalDateTime? = null) =
        data.save(DeadlineFixtures.openEvent(data.host, recruitmentStartAt = recruitmentStartAt, recruitmentEndAt = recruitmentEndAt))

    private fun posting(closesOn: LocalDate) = data.save(TestFixtures.jobPosting(expiresAt = closesOn.atStartOfDay()))

    private fun card(closesOn: LocalDate) = data.save(DeadlineFixtures.program(data.organization, recruitEndDate = closesOn))

    @Test
    fun `회차마다 고른 날과 시각에 맞는 공고만 알린다`() {
        val nurse = data.user()
        val evening = data.user().also { user ->
            data.settings(user) { DeadlineFixtures.settings(it, daysBefore = setOf(7, 0), hour = 20) }
        }
        val dueInThreeDays = event(recruitmentEndAt = today.plusDays(3).atTime(23, 59, 59))
        val dueTomorrow = posting(closesOn = today.plusDays(1))
        val copy = data.save(TestFixtures.hospitalJobPosting(expiresAt = today.plusDays(1).atStartOfDay(), duplicateOfId = dueTomorrow.id))
        val dueInAWeek = card(closesOn = today.plusDays(7))
        val dueTonight = event(recruitmentEndAt = today.atTime(21, 0))
        // 날짜가 하루 어긋나거나, 저녁 8시에 알리면 곧바로 마감하는 것은 어느 회차에도 들지 않는다
        val others = listOf(
            event(recruitmentEndAt = today.plusDays(4).atStartOfDay()),
            event(recruitmentEndAt = today.plusDays(2).atTime(23, 59, 59)),
            event(recruitmentEndAt = today.atTime(20, 59)),
        )
        for (user in listOf(nurse, evening)) {
            (others + dueInThreeDays + dueTonight).forEach { data.bookmark(user, it) }
            listOf(dueTomorrow, copy).forEach { data.bookmark(user, it) }
            data.bookmark(user, dueInAWeek)
        }

        runAt(today.atTime(9, 0))
        assertThat(alarmsOf(nurse).map { it.type to (it.event?.id ?: it.jobPosting?.id) }).containsExactlyInAnyOrder(
            AlarmType.RECRUITMENT_END to dueInThreeDays.id,
            AlarmType.JOB_RECRUITMENT_END to dueTomorrow.id,
        )
        assertThat(alarmsOf(evening)).isEmpty()

        runAt(today.atTime(20, 0))
        assertThat(alarmsOf(nurse)).hasSize(2)
        assertThat(alarmsOf(evening).map { it.type to (it.event?.id ?: it.volunteerProgram?.id) }).containsExactlyInAnyOrder(
            AlarmType.VOLUNTEER_RECRUITMENT_END to dueInAWeek.id,
            AlarmType.RECRUITMENT_END to dueTonight.id,
        )
        assertThat(pushes.map { it.userId }).containsExactly(nurse.id, evening.id)
        assertThat(data.inTransaction { runRepository.findAll().associate { it.slotAt to it.alarmCount } })
            .isEqualTo(mapOf(9 to 2, 12 to 0, 20 to 2).mapKeys { (hour, _) -> today.atTime(hour, 0) })
    }

    @Test
    fun `두 서버가 같은 회차를 함께 돌려도 한 사람에게 한 번만 보낸다`() {
        val nurses = List(5) { data.user() }
        val posting = posting(closesOn = today.plusDays(3))
        nurses.forEach { data.bookmark(it, posting) }
        every { pushSender.sendAfterCommit(any()) } answers {
            pushes += firstArg<List<SubscriptionPush>>()
            // 다른 서버가 그 사이 들어올 시간을 준다
            Thread.sleep(300)
        }

        // 임대는 서버마다 다른 이름으로 잡는다. 한 프로세스 안에 서버를 둘 띄운 것처럼 만든다
        val servers = List(2) {
            DeadlineAlarmService(SchedulerLeaseService(leaseRepository, transactionTemplate), runRepository, planner, writer, discordService)
        }
        together(servers.size) { index -> servers[index].sendDueSlots(DeadlineFixtures.clockAt(today.atTime(9, 0))) }
        servers.forEach { it.sendDueSlots(DeadlineFixtures.clockAt(today.atTime(9, 5))) }

        nurses.forEach { assertThat(alarmsOf(it)).hasSize(1) }
        assertThat(pushes.map { it.userId }).containsExactlyInAnyOrderElementsOf(nurses.map { it.id!! })
        assertThat(data.inTransaction { runRepository.findAll().map(DeadlineAlarmRun::slotAt) }).containsExactly(today.atTime(9, 0))
    }

    @Test
    fun `설정을 처음 저장하는 요청이 겹쳐도 모두 성공하고 한 행만 남는다`() {
        val nurse = data.user()

        val statuses = together(6) { index ->
            mockMvc.perform(
                put("/api/v1/deadline-alarms/settings")
                    .header("Authorization", authHeader(nurse.id!!))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"daysBefore":[7,1],"hour":${if (index % 2 == 0) 12 else 20},"applicationStart":false,"postingChanged":true}""")
            ).andReturn().response.status
        }

        assertThat(statuses).containsOnly(200)
        val saved = data.inTransaction { settingsRepository.findAll().single { it.userId == nurse.id }.toPreference() }
        assertThat(saved.daysBefore).containsExactly(7, 1)
        assertThat(saved.hour).isIn(12, 20)
        assertThat(saved.applicationStart).isFalse()
    }

    @Test
    fun `알림함은 읽음 조건이 없어도, 있어도 읽힌다`() {
        val nurse = data.user()
        val posting = posting(closesOn = today.plusDays(3))
        data.save(Alarm(user = nurse, jobPosting = posting, type = AlarmType.JOB_SUBSCRIPTION_KEYWORD, isRead = true))
        data.save(Alarm(user = nurse, jobPosting = posting, type = AlarmType.JOB_CHANGED, title = "지원 자격이 바뀌었어요"))
        for (daysBefore in listOf(3L, 1L)) {
            val event = event(recruitmentEndAt = today.plusDays(daysBefore).atTime(18, 0))
            data.save(Alarm(user = nurse, event = event, type = AlarmType.RECRUITMENT_END, title = "세미나 마감 ${daysBefore}일 전"))
        }

        fun inbox(vararg params: Pair<String, String>) = mockMvc.perform(
            get("/api/v2/alarms").header("Authorization", authHeader(nurse.id!!)).apply { params.forEach { (name, value) -> param(name, value) } }
        ).andExpect(status().isOk)

        inbox("includeAll" to "true").andExpect(jsonPath("$.content[*].type", contains("RECRUITMENT_END", "RECRUITMENT_END", "JOB_CHANGED", "JOB_SUBSCRIPTION_KEYWORD")))
        inbox("includeAll" to "true", "isRead" to "false").andExpect(jsonPath("$.content[*].type", contains("RECRUITMENT_END", "RECRUITMENT_END", "JOB_CHANGED")))
        inbox("isRead" to "true").andExpect(jsonPath("$.content[*].type", contains("JOB_SUBSCRIPTION_KEYWORD")))
        // 기본 요청은 모집 마감을 늘 "내일" 이라고 적는 앱이 보낸다
        inbox().andExpect(jsonPath("$.content[*].type", contains("RECRUITMENT_END", "JOB_SUBSCRIPTION_KEYWORD")))
            .andExpect(jsonPath("$.content[0].title").value("세미나 마감 1일 전"))
    }

    @Test
    fun `두 서버가 함께 동기화하면 나중 서버는 앞의 반영을 기다렸다가 견줘, 바뀐 공고를 한 번만 찾는다`() {
        fun batch(closesOn: LocalDate) = JobFetchBatch(
            postings = listOf(
                JobFetchResult(
                    externalId = "K-SYNC-RACE",
                    isActive = true,
                    detail = JobPostingWork24Detail(
                        wantedTitle = "병동 간호사 모집",
                        jobsCd = "304000",
                        receiptCloseDt = closesOn.format(DateTimeFormatter.BASIC_ISO_DATE),
                        expiresAt = closesOn.atStartOfDay(),
                    ),
                    company = CompanyFetchResult(corpNm = "동기화 병원"),
                )
            ),
            activeExternalIds = setOf("K-SYNC-RACE"),
            isCompleteSnapshot = false,
        )
        jobSyncWriter.write(SourceType.WORK24, batch(today.plusDays(10)), LocalDateTime.now())
        val extended = batch(today.plusDays(17))
        val written = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        try {
            // 먼저 온 서버는 다 쓴 뒤에도 커밋까지 시간이 걸린다
            val first = executor.submit(
                Callable {
                    data.inTransaction {
                        jobSyncWriter.write(SourceType.WORK24, extended, LocalDateTime.now()).changes.also {
                            written.countDown()
                            Thread.sleep(1_000)
                        }
                    }
                }
            )
            assertThat(written.await(30, TimeUnit.SECONDS)).isTrue()

            val second = jobSyncWriter.write(SourceType.WORK24, extended, LocalDateTime.now()).changes

            assertThat(first.get(30, TimeUnit.SECONDS).single().deadline?.after?.date).isEqualTo(today.plusDays(17))
            assertThat(second).isEmpty()
        } finally {
            executor.shutdownNow()
            data.inTransaction {
                entityManager.createQuery("SELECT p FROM JobPosting p WHERE p.wantedAuthNo = 'K-SYNC-RACE'", JobPosting::class.java)
                    .resultList.forEach(entityManager::remove)
                entityManager.createQuery("DELETE FROM JobSyncState s").executeUpdate()
            }
        }
    }

    /** [count] 개의 요청을 같은 때에 시작한다 */
    private fun <T> together(count: Int, request: (Int) -> T): List<T> {
        val start = CyclicBarrier(count)
        val executor = Executors.newFixedThreadPool(count)
        try {
            return List(count) { index ->
                executor.submit(
                    Callable {
                        start.await(30, TimeUnit.SECONDS)
                        request(index)
                    }
                )
            }.map { it.get(60, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }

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
