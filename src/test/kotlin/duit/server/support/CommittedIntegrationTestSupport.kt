package duit.server.support

import duit.server.application.security.DeviceSession
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.friend.entity.Friendship
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.user.entity.User
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 요청마다 실제로 커밋하는 통합 테스트. 커밋 뒤에 하는 일, 요청 사이에 남는 상태, 동시 요청을 확인한다.
 * 만든 회원과 공고는 테스트가 끝날 때 지운다. 회원을 가리키는 행은 함께 지워진다
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class CommittedIntegrationTestSupport : IntegrationTestSupport() {

    @Autowired
    protected lateinit var transactionTemplate: TransactionTemplate

    private val userIds = mutableListOf<Long>()
    private val jobPostings = mutableListOf<JobPosting>()

    protected fun createUser(nickname: String = "회원"): Long {
        val name = "$nickname-${UUID.randomUUID().toString().take(8)}"
        val user: User = TestFixtures.user(nickname = name, providerId = name)
        transactionTemplate.executeWithoutResult { entityManager.persist(user) }
        return user.id!!.also(userIds::add)
    }

    /** [userId] 가 로그인한 기기. [authHeader] 에 넘기면 그 기기의 토큰이 된다 */
    protected fun createDevice(
        userId: Long,
        name: String = "iPhone",
        pushToken: String? = null,
        platform: DevicePlatform = DevicePlatform.IPHONE,
    ): DeviceSession =
        transactionTemplate.execute {
            val user = entityManager.find(User::class.java, userId)
            val device = LoginDevice(
                user = user, deviceKey = UUID.randomUUID().toString(), name = name, platform = platform,
                authTime = 0, openedAt = LocalDateTime.now().minusDays(1),
            ).also(entityManager::persist)
            pushToken?.let { user.registerDeviceToken(it, device) }
            device.session
        }!!

    protected fun authHeader(userId: Long, device: DeviceSession): String =
        "Bearer ${jwtTokenProvider.createAccessToken(userId, device)}"

    /** [userId] 가 [device] 에서 보내는 요청 */
    protected fun callFrom(device: DeviceSession, method: HttpMethod, path: String, userId: Long, body: Any? = null): ResultActions =
        mockMvc.perform(
            request(method, path).header("Authorization", authHeader(userId, device)).apply {
                body?.let { contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(it)) }
            }
        )

    /** 두 사람은 이미 친구다. @return [userId] 와 [otherId] 의 친구 목록에서 상대를 가리키는 번호 */
    protected fun createFriendship(userId: Long, otherId: Long, createdAt: LocalDateTime = LocalDateTime.now()): Pair<Long, Long> =
        transactionTemplate.execute {
            val user = entityManager.getReference(User::class.java, userId)
            val other = entityManager.getReference(User::class.java, otherId)
            val mine = Friendship(user = user, friend = other, createdAt = createdAt).also(entityManager::persist)
            val theirs = Friendship(user = other, friend = user, createdAt = createdAt).also(entityManager::persist)
            mine.id!! to theirs.id!!
        }!!

    /** 근무표에 적어 둔 날들. 값은 근무 종류 번호다 (D, E, N, O …) */
    protected fun createDuties(userId: Long, vararg duties: Pair<LocalDate, String>) = transactionTemplate.executeWithoutResult {
        val user = entityManager.getReference(User::class.java, userId)
        duties.forEach { (date, typeId) ->
            entityManager.persist(DutyDay(DutyDayId(userId, date), user).apply { detail = DutyDayDetail(typeId) })
        }
    }

    protected fun createJobPosting(posting: JobPosting): Long {
        transactionTemplate.executeWithoutResult { entityManager.persist(posting) }
        return posting.id!!.also { jobPostings += posting }
    }

    /** [userId] 의 알림함에 들어온 글 알람 (온 순서) */
    protected fun messagesTo(userId: Long): List<Alarm> = transactionTemplate.execute {
        entityManager.createQuery("SELECT a FROM Alarm a WHERE a.user.id = :userId AND a.title IS NOT NULL ORDER BY a.id", Alarm::class.java)
            .setParameter("userId", userId).resultList
    }!!

    @AfterEach
    fun deleteCreated() {
        transactionTemplate.executeWithoutResult {
            userIds.forEach { userId ->
                // 앞의 세 테이블의 외래키에는 ON DELETE CASCADE 가 없다
                listOf("alarms WHERE user_id", "user_device_tokens WHERE user_id", "admins WHERE user_id", "users WHERE id")
                    .forEach { deleteWhere(it, userId) }
            }
            jobPostings.forEach { posting ->
                deleteWhere("job_postings WHERE id", posting.id!!)
                posting.company?.let { deleteWhere("companies WHERE id", it.id!!) }
            }
        }
        userIds.clear()
        jobPostings.clear()
    }

    private fun deleteWhere(target: String, id: Long) {
        entityManager.createNativeQuery("DELETE FROM $target = :id").setParameter("id", id).executeUpdate()
    }

    /** [count] 개의 스레드가 한꺼번에 [action] 을 한다. 결과(실패하면 예외)를 모두 모아 준다 */
    protected fun <T> concurrently(count: Int, action: (Int) -> T): List<Result<T>> {
        val executor = Executors.newFixedThreadPool(count)
        try {
            val ready = CountDownLatch(count)
            val start = CountDownLatch(1)
            val futures = (0 until count).map { index ->
                executor.submit(Callable {
                    ready.countDown()
                    start.await()
                    runCatching { action(index) }
                })
            }
            ready.await(10, TimeUnit.SECONDS)
            start.countDown()
            return futures.map { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }
}
