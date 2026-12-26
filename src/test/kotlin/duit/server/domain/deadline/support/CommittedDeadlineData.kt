package duit.server.domain.deadline.support

import duit.server.domain.deadline.entity.DeadlineAlarmSettings
import duit.server.domain.event.entity.Event
import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.support.fixture.TestFixtures
import jakarta.persistence.EntityManager
import org.springframework.transaction.support.TransactionTemplate

/**
 * 커밋한 마감 알림 데이터. 회차는 트랜잭션을 나눠 돌므로 테스트 트랜잭션 안에서 만든 행은 보지 못한다.
 * 다른 테스트에 행을 남기지 않게 [deleteAll] 로 지운다
 */
class CommittedDeadlineData(
    private val entityManager: EntityManager,
    private val transactionTemplate: TransactionTemplate,
) {
    private val prefix = "deadline-${System.nanoTime()}"
    private var sequence = 0
    private val created = mutableListOf<Any>()

    val host: Host by lazy { save(TestFixtures.host(name = prefix)) }
    val organization: VolunteerOrganization by lazy { save(DeadlineFixtures.organization()) }

    fun <T : Any> save(entity: T): T = inTransaction { entity.also(entityManager::persist) }.also(created::add)

    fun <T> inTransaction(block: () -> T): T = transactionTemplate.execute { block() } as T

    fun user(settings: AlarmSettings = AlarmSettings()): User {
        val key = "$prefix-${sequence++}"
        return save(TestFixtures.user(nickname = key, providerId = key, alarmSettings = settings, deviceToken = "token-$key"))
    }

    /** 키를 회원에게서 받는 엔티티라(@MapsId) 이 트랜잭션이 아는 회원으로 만들어야 저장된다 */
    fun settings(user: User, create: (User) -> DeadlineAlarmSettings) = inTransaction {
        entityManager.persist(create(entityManager.getReference(User::class.java, user.id)))
    }

    fun bookmark(user: User, event: Event) = save(TestFixtures.bookmark(user, event))

    fun bookmark(user: User, posting: JobPosting) = save(TestFixtures.jobBookmark(user, posting))

    fun bookmark(user: User, program: VolunteerProgram) = save(VolunteerBookmark(user = user, program = program))

    /** 키를 회원에게서 받는 엔티티라 [settings] 처럼 저장한다 */
    fun application(user: User, posting: JobPosting, detail: JobApplicationDetail): JobApplication = inTransaction {
        DeadlineFixtures.application(entityManager.getReference(User::class.java, user.id), posting, detail).also(entityManager::persist)
    }

    fun deleteAll() = inTransaction {
        val users = created.filterIsInstance<User>().mapNotNull(User::id)
        listOf("Alarm", "DeadlineAlarmSettings", "Bookmark", "JobBookmark", "VolunteerBookmark", "JobApplication", "UserDeviceToken")
            .forEach { delete("$it e WHERE e.user.id IN :ids", users) }
        delete("User u WHERE u.id IN :ids", users)
        delete("VolunteerProgram p WHERE p.id IN :ids", created.filterIsInstance<VolunteerProgram>().mapNotNull(VolunteerProgram::id))
        delete("VolunteerOrganization o WHERE o.id IN :ids", created.filterIsInstance<VolunteerOrganization>().mapNotNull(VolunteerOrganization::id))
        val events = created.filterIsInstance<Event>().mapNotNull(Event::id)
        listOf("View v WHERE v.event.id IN :ids", "EventHost h WHERE h.event.id IN :ids", "Event e WHERE e.id IN :ids").forEach { delete(it, events) }
        delete("Host h WHERE h.id IN :ids", created.filterIsInstance<Host>().mapNotNull(Host::id))
        val postings = created.filterIsInstance<JobPosting>()
        delete("JobPosting p WHERE p.id IN :ids", postings.mapNotNull(JobPosting::id))
        delete("Company c WHERE c.id IN :ids", postings.mapNotNull { it.company?.id })
        entityManager.createQuery("DELETE FROM DeadlineAlarmRun r").executeUpdate()
        created.clear()
    }

    private fun delete(target: String, ids: Collection<Long>) {
        if (ids.isNotEmpty()) entityManager.createQuery("DELETE FROM $target").setParameter("ids", ids).executeUpdate()
    }
}
