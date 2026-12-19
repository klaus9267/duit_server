package duit.server.domain.alarm.entity

import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerProgram
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 알람 — 이벤트, 채용공고 또는 봉사 카드 알람.
 *
 * - 북마크·구독 기반 이벤트 알람: [event] 만 채워짐
 * - 구독 기반 채용 알람:          [jobPosting] 만 채워짐
 * - 봉사 피드 알람(구독·북마크):   [volunteerProgram] 만 채워짐
 *
 * 셋 중 정확히 하나만 채워져야 함 — [init] 에서 강제.
 *
 * UNIQUE (user_id, event_id, type) 는 이벤트 알람, UNIQUE (user_id, volunteer_program_id, type) 는 봉사 알람 dedup 용.
 * 같은 봉사 카드가 마감 뒤 다시 열리면 새 행 대신 있던 알람을 다시 올린다 ([raiseAgain]).
 * 채용 알람(event_id IS NULL) 은 NULL distinct 로 DB dedup 미작동 → SubscriptionNotificationService 가 미리 조회해 거른다.
 *
 * 구독 알람은 [subscriptionLabel] 에 알림을 울린 구독 대상 이름을 남긴다 (키워드, 주최명, 회사명, 행사 유형명).
 * 구독을 지운 뒤에도 "왜 받았는지" 를 보여 주고, 아침 묶음 푸시 문구를 만드는 데 쓴다.
 *
 * 조용한 시간에 만든 구독 알람은 [pushPending] 으로 푸시를 미뤄 두고, 아침에 사용자당 한 건으로 보낸 뒤 지운다.
 */
@Entity
@Table(
    name = "alarms",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_user_event_type", columnNames = ["user_id", "event_id", "type"]),
        UniqueConstraint(name = "uk_alarms_user_volunteer_type", columnNames = ["user_id", "volunteer_program_id", "type"]),
    ],
    indexes = [
        // 아침 묶음 푸시: 미뤄 둔 푸시가 남은 알람 조회
        Index(name = "idx_alarms_push_pending", columnList = "push_pending"),
    ]
)
@EntityListeners(AuditingEntityListener::class)
class Alarm(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    val user: User,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    val event: Event? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_posting_id")
    val jobPosting: JobPosting? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "volunteer_program_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val volunteerProgram: VolunteerProgram? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    val type: AlarmType,

    @Column(nullable = false)
    var isRead: Boolean = false,

    @Column(name = "subscription_label", length = SUBSCRIPTION_LABEL_LENGTH)
    val subscriptionLabel: String? = null,

    /** 조용한 시간이라 아직 보내지 않은 푸시가 있다. 아침에 보내고 지운다 ([duit.server.domain.subscription.service.SubscriptionDigestService]) */
    @Column(name = "push_pending", nullable = false)
    var pushPending: Boolean = false,

    // var: 다시 연 봉사 카드의 알람을 새 알람처럼 올린다 ([raiseAgain])
    @CreatedDate
    var createdAt: LocalDateTime = LocalDateTime.now(),
) {
    init {
        require(listOfNotNull(event, jobPosting, volunteerProgram).size == 1) {
            "Alarm 은 event, jobPosting, volunteerProgram 중 정확히 하나만 가져야 합니다 " +
                "(현재: event=$event, jobPosting=$jobPosting, volunteerProgram=$volunteerProgram)"
        }
    }

    /** 같은 대상의 일이 다시 일어났다 (마감한 봉사가 다시 열림). 알림함 맨 위로, 안 읽음으로 */
    fun raiseAgain(now: LocalDateTime) {
        createdAt = now
        isRead = false
    }

    companion object {
        const val SUBSCRIPTION_LABEL_LENGTH = 100
    }
}