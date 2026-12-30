package duit.server.domain.user.controller

import com.google.api.core.ApiFuture
import com.google.api.core.ApiFutures
import com.google.firebase.auth.FirebaseAuth
import com.zaxxer.hikari.HikariDataSource
import duit.server.domain.assistant.entity.AssistantThread
import duit.server.domain.calendarfeed.entity.CalendarFeed
import duit.server.domain.calendarfeed.entity.CalendarFeedContent
import duit.server.domain.calendarfeed.entity.DutyNameStyle
import duit.server.domain.deadline.entity.DeadlineAlarmSettings
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.diary.entity.DiaryContent
import duit.server.domain.diary.entity.DiaryEntry
import duit.server.domain.diary.entity.DiaryEntryId
import duit.server.domain.diary.entity.DiaryPhoto
import duit.server.domain.diary.entity.DiaryPhotoId
import duit.server.domain.diary.entity.DiaryVault
import duit.server.domain.diary.entity.WrappedDiaryKey
import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.duty.entity.DutyLink
import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.event.entity.Event
import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.entity.FriendLink
import duit.server.domain.friend.entity.FriendLinkKind
import duit.server.domain.friend.entity.FriendRequest
import duit.server.domain.friend.entity.Friendship
import duit.server.domain.friend.entity.NearbyPerson
import duit.server.domain.friend.entity.NearbyPress
import duit.server.domain.friend.entity.UserBlock
import duit.server.domain.host.entity.Host
import duit.server.domain.image.entity.PrivateImage
import duit.server.domain.image.entity.PrivateImageId
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationId
import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupGuest
import duit.server.domain.meetup.entity.MeetupPlan
import duit.server.domain.profile.entity.PublicProfile
import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.entity.PlusSubscription
import duit.server.domain.report.entity.UserReport
import duit.server.domain.report.entity.UserReportReason
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncDocumentId
import duit.server.domain.sync.entity.SyncState
import duit.server.domain.user.entity.User
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.wake.entity.WakeAlarmKind
import duit.server.domain.wake.entity.WakeHelper
import duit.server.domain.wake.entity.WakePhone
import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardInvite
import duit.server.domain.ward.entity.WardJoinRequest
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.WardPerson
import duit.server.domain.ward.entity.WardRoster
import duit.server.domain.ward.entity.WardRosterFill
import duit.server.domain.ward.entity.WardRosterFillId
import duit.server.domain.ward.entity.WardRules
import duit.server.domain.ward.entity.WardVisibility
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 외래키 위반과 커밋 뒤에 하는 일은 실제로 커밋해야 드러난다. 테스트 트랜잭션에 합류하면 롤백되어 탈퇴가 막혀도 통과한다.
 * 그래서 NOT_SUPPORTED 로 실행하고 픽스처는 직접 지운다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("DELETE /api/v1/users - 회원 탈퇴 (실제 커밋)")
class UserWithdrawalIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var firebaseAuth: FirebaseAuth

    private lateinit var host: Host
    private lateinit var event: Event
    private lateinit var jobPosting: JobPosting
    private lateinit var member: User
    private lateinit var other: User
    private lateinit var ward: Ward

    @BeforeEach
    fun setUpCommittedFixtures() {
        transactionTemplate.executeWithoutResult {
            host = TestFixtures.host(name = "탈퇴 주최").also(entityManager::persist)
            event = TestFixtures.event(title = "탈퇴 행사", host = host).also(entityManager::persist)
            jobPosting = TestFixtures.jobPosting(title = "탈퇴 공고").also(entityManager::persist)
            member = TestFixtures.user(nickname = "탈퇴회원", providerId = UID, deviceToken = "withdraw-token")
                .also(entityManager::persist)
            other = TestFixtures.user(nickname = "남는회원", providerId = "$UID-other").also(entityManager::persist)
            val company = jobPosting.company!!
            val now = LocalDateTime.now()
            val diaryKey = WrappedDiaryKey(ByteArray(16), memoryKib = 65_536, iterations = 3, parallelism = 1, wrappedKey = ByteArray(61))
            val loginDevice = LoginDevice(
                user = member, deviceKey = "withdraw-device-key", name = "iPhone", platform = DevicePlatform.IPHONE,
                authTime = 0, openedAt = now,
            )
            val wakePhone = WakePhone(user = member, loginDevice = loginDevice, confirmedAt = now)
            val friendships = listOf(member to other, other to member).map { (user, friend) -> Friendship(user = user, friend = friend, createdAt = now) }
            ward = Ward(null, "탈퇴병원", "72병동", WardRules(approvalRequired = false, openUpload = true), WardInvite("WTHDRW", "withdraw-ward", now), now)
                .also(entityManager::persist)
            val wardMember = WardMember(ward = ward, user = member, name = "강예린", visibility = WardVisibility.ALL, owner = true, joinedAt = now)
            val monthStart = LocalDate.of(2026, 12, 1)
            val meetups = listOf(member, other).map { Meetup(user = it, meetOn = now.toLocalDate(), plan = MeetupPlan(settled = false)) }
            listOf(
                TestFixtures.admin(user = member, adminId = "withdraw-admin"),
                TestFixtures.bookmark(user = member, event = event),
                TestFixtures.alarm(user = member, event = event),
                TestFixtures.jobBookmark(user = member, jobPosting = jobPosting),
                TestFixtures.companyBookmark(user = member, company = company),
                Subscription(user = member, type = SubscriptionType.JOB_COMPANY, company = company),
                Subscription(user = member, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"),
                AssistantThread(user = member),
                loginDevice,
                DeadlineAlarmSettings(
                    user = member,
                    weekBefore = true,
                    threeDaysBefore = true,
                    dayBefore = true,
                    sameDay = true,
                    alarmHour = 9,
                    applicationStart = true,
                    postingChanged = true,
                ),
                SyncState(user = member, epoch = 1),
                SyncDocument(SyncDocumentId(member.id!!, "dutyMonths", "2026-12"), member),
                DutyType(DutyTypeId(member.id!!, "D"), member),
                DutyDay(DutyDayId(member.id!!, LocalDate.of(2026, 12, 26)), member),
                JobApplication(JobApplicationId(member.id!!, jobPosting.id!!), member, postingSchedule = null),
                PrivateImage(PrivateImageId(member.id!!, "a".repeat(64)), member, ByteArray(1), now),
                PublicProfile(user = member),
                *friendships.toTypedArray(),
                *meetups.toTypedArray(),
                *friendships.zip(meetups) { friendship, meetup -> MeetupGuest(meetup = meetup, friendship = friendship) }.toTypedArray(),
                DutyLink(user = member, token = "withdraw-duty-link", hidesPast = true, showsSleep = true),
                CalendarFeed(
                    user = member, token = "withdraw-feed", content = CalendarFeedContent.DUTY,
                    nameStyle = DutyNameStyle.NAME, includesDaysOff = true, timed = false,
                ),
                FriendGroup(user = member, name = "동기"),
                FriendLink(user = member, token = "withdraw-link", kind = FriendLinkKind.ONE, createdAt = now),
                FriendRequest(requester = other, receiver = member, requestedAt = now),
                NearbyPerson(user = member, code = "WITHDRAW", codeIssuedAt = now, seenAt = now),
                NearbyPress(user = member, target = other, pressedAt = now),
                UserBlock(user = member, blocked = other, createdAt = now),
                UserBlock(user = other, blocked = member, createdAt = now),
                wardMember,
                WardPerson(ward = ward, maskedName = "강○린", nameHash = "a".repeat(64), member = wardMember),
                WardJoinRequest(ward = ward, user = member, name = "강예린", visibility = WardVisibility.ALL, invited = true, requestedAt = now),
                WardRoster(null, ward, monthStart, types = emptyMap(), uploader = member, uploadedAt = now),
                WardRosterFill(WardRosterFillId(member.id!!, monthStart), member, now, requestCount = 1),
                UserReport(reporter = member, reported = other, reason = UserReportReason.HARASSMENT, reportedName = "남는회원", createdAt = now),
                DiaryVault(member, "diary-vault-id-0001", diaryKey, diaryKey, epoch = 1),
                DiaryEntry(DiaryEntryId(member.id!!, "a".repeat(22)), member, DiaryContent(null, null), revision = 1, now),
                DiaryPhoto(DiaryPhotoId(member.id!!, "a".repeat(64)), member, ByteArray(1), now),
                PlusSubscription(user = member, store = PlusStore.APPLE, purchaseKey = "withdraw-purchase", createdAt = now),
                wakePhone,
                WakeAlarm(phone = wakePhone, dutyDate = now.toLocalDate(), kind = WakeAlarmKind.WAKE, ringsAt = now),
                WakeHelper(user = member, helper = other, requestedAt = now),
                WakeHelper(user = other, helper = member, requestedAt = now),
            ).forEach(entityManager::persist)
            member.deviceTokens.single().loginDevice = loginDevice
        }
        stubFirebaseDeletion { ApiFutures.immediateFuture(null) }
    }

    @AfterEach
    fun deleteCommittedFixtures() {
        transactionTemplate.executeWithoutResult {
            // 탈퇴가 막혀 실패한 테스트도 다음 테스트에 행을 남기지 않는다
            OWNED_ENTITIES.forEach { deleteWhere("$it e WHERE e.user.id = :id", member.id) }
            listOf(member, other).forEach { deleteWhere("User u WHERE u.id = :id", it.id) }
            deleteWhere("Ward w WHERE w.id = :id", ward.id)
            deleteWhere("JobPosting jp WHERE jp.id = :id", jobPosting.id)
            deleteWhere("Company c WHERE c.id = :id", jobPosting.company!!.id)
            deleteWhere("View v WHERE v.event.id = :id", event.id)
            deleteWhere("Event e WHERE e.id = :id", event.id)
            deleteWhere("Host h WHERE h.id = :id", host.id)
        }
    }

    @Test
    fun `구독·북마크·알림이 있는 회원도 탈퇴되고 가진 데이터가 모두 지워진다`() {
        withdraw()

        assertFalse(userRepository.existsById(member.id!!))
        assertEquals(emptyList<String>(), OWNED_ENTITIES.filter { countOwned(it) > 0 })
    }

    @Test
    fun `Firebase 계정은 탈퇴가 커밋된 뒤 DB 커넥션을 쥐지 않고 지운다`() {
        var heldConnections = -1
        var memberExists = true
        stubFirebaseDeletion {
            heldConnections = jdbcTemplate.dataSource!!.unwrap(HikariDataSource::class.java).hikariPoolMXBean.activeConnections
            // 다른 스레드에서 봐야 이 요청의 트랜잭션에 합류하지 않고 커밋된 상태가 보인다
            memberExists = CompletableFuture.supplyAsync { userRepository.existsById(member.id!!) }.get()
            ApiFutures.immediateFuture(null)
        }

        withdraw()

        assertFalse(memberExists)
        assertEquals(0, heldConnections)
    }

    @Test
    fun `Firebase 계정을 지우지 못해도 탈퇴는 끝난다`() {
        stubFirebaseDeletion { ApiFutures.immediateFailedFuture(IllegalStateException("Firebase 장애")) }

        withdraw()

        assertFalse(userRepository.existsById(member.id!!))
    }

    @Test
    fun `응답을 받지 못한 앱이 다시 요청해도 204 로 끝난다`() {
        withdraw()
        withdraw()
    }

    @Test
    fun `앞의 탈퇴가 끝나기 전에 다시 요청해도 둘 다 204 로 끝난다`() {
        val start = CountDownLatch(1)
        val requests = List(2) {
            CompletableFuture.runAsync {
                start.await()
                withdraw()
            }
        }

        start.countDown()

        requests.forEach { it.get(10, TimeUnit.SECONDS) }
        assertFalse(userRepository.existsById(member.id!!))
    }

    @Test
    fun `회원을 가리키는 외래키는 탈퇴할 때 행을 지우거나 비운다`() {
        val deletedByUserCascade = setOf("admins", "alarms", "bookmarks", "user_device_tokens")
        val deletedByWithdraw = setOf("subscriptions", "job_bookmarks", "company_bookmarks")

        val tablesWithoutDbCascade = jdbcTemplate.queryForList(
            """
            SELECT LOWER(child.TABLE_NAME)
            FROM INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS fk
            JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS child
              ON child.CONSTRAINT_SCHEMA = fk.CONSTRAINT_SCHEMA AND child.CONSTRAINT_NAME = fk.CONSTRAINT_NAME
            JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS parent
              ON parent.CONSTRAINT_SCHEMA = fk.UNIQUE_CONSTRAINT_SCHEMA AND parent.CONSTRAINT_NAME = fk.UNIQUE_CONSTRAINT_NAME
            WHERE LOWER(parent.TABLE_NAME) = 'users' AND fk.DELETE_RULE NOT IN ('CASCADE', 'SET NULL')
            """,
            String::class.java,
        ).toSet()

        assertEquals(
            deletedByUserCascade + deletedByWithdraw,
            tablesWithoutDbCascade,
            "회원을 가리키는 테이블이 늘었으면 @OnDelete(CASCADE) 를 붙이거나 UserService.withdraw 에서 지운다. 아니면 그 행이 있는 회원은 탈퇴할 수 없다",
        )
    }

    private fun withdraw() {
        mockMvc.perform(delete("/api/v1/users").header("Authorization", authHeader(member.id!!)))
            .andExpect(status().isNoContent)
    }

    private fun stubFirebaseDeletion(answer: () -> ApiFuture<Void>) {
        Mockito.doAnswer { answer() }.`when`(firebaseAuth).deleteUserAsync(UID)
    }

    private fun countOwned(entity: String): Long = transactionTemplate.execute {
        entityManager.createQuery("SELECT COUNT(e) FROM $entity e WHERE e.user.id = :id", Long::class.javaObjectType)
            .setParameter("id", member.id).singleResult
    }!!

    private fun deleteWhere(target: String, id: Long?) {
        entityManager.createQuery("DELETE FROM $target").setParameter("id", id).executeUpdate()
    }

    companion object {
        private const val UID = "withdraw-uid"
        private val OWNED_ENTITIES = listOf(
            "Admin", "Bookmark", "Alarm", "UserDeviceToken", "JobBookmark", "CompanyBookmark", "Subscription", "AssistantThread",
            "LoginDevice", "DeadlineAlarmSettings", "SyncState", "SyncDocument", "DutyType", "DutyDay", "JobApplication", "PrivateImage",
            "PublicProfile", "Friendship", "FriendGroup", "FriendLink", "UserBlock", "NearbyPerson", "NearbyPress",
            "Meetup", "DutyLink", "CalendarFeed", "WardMember", "WardJoinRequest", "WardRosterFill", "DiaryVault", "DiaryEntry", "DiaryPhoto",
            "PlusSubscription", "WakePhone", "WakeHelper",
        )
    }
}
