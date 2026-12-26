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
 * 알람 — 이벤트, 채용공고, 봉사 카드 알람과 가리키는 대상이 없는 글 알람.
 *
 * - 북마크·구독 기반 이벤트 알람: [event] 만 채워짐
 * - 북마크·구독 기반 채용 알람:   [jobPosting] 만 채워짐
 * - 봉사 피드 알람(구독·북마크):   [volunteerProgram] 만 채워짐
 * - 글 알람:                     셋 다 비고 [title] 이 있음 ([duit.server.domain.alarm.service.MessageAlarmService])
 *
 * 대상은 많아야 하나, 대상이 없으면 [title] 이 있어야 함 — [init] 에서 강제.
 *
 * 한 사용자에게 같은 대상의 같은 종류 알람은 한 행이다. 같은 일이 다시 생기면(마감이 더 가까워짐, 공고가 또 바뀜, 마감한 봉사가 다시 열림)
 * 새 행 대신 있던 알람을 다시 올린다 ([raiseAgain]).
 * 이벤트는 UNIQUE (user_id, event_id, type), 봉사는 UNIQUE (user_id, volunteer_program_id, type) 가 겹침을 막는다.
 * 채용 알람(event_id IS NULL) 은 NULL distinct 로 DB dedup 미작동 → 만드는 쪽이 미리 조회해 거른다.
 *
 * [title]·[body] 는 알림함에 그대로 보여 줄 글이다. 앱이 모르는 [type] 도 이 글로 보여 주므로 새로 더하는 종류는 [title] 을 꼭 채운다.
 * 예전부터 있던 종류는 비어 있을 수 있고, 그때는 앱이 [type] 과 대상으로 문구를 만든다. [link] 는 대상이 없는 알람을 눌렀을 때 열 곳이다.
 *
 * 구독 알람은 [subscriptionLabel] 에 알림을 울린 구독 대상 이름을 남긴다 (키워드, 주최명, 회사명, 행사 유형명).
 * 구독을 지운 뒤에도 "왜 받았는지" 를 보여 주고, 아침 묶음 푸시 문구를 만드는 데 쓴다.
 *
 * 조용한 시간에 만든 알람은 [pushPending] 으로 푸시를 미뤄 두고, 아침에 사용자당 한 건으로 보낸 뒤 지운다.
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

    @Column(length = TITLE_LENGTH)
    var title: String? = null,

    @Column(length = BODY_LENGTH)
    var body: String? = null,

    @Column(length = LINK_LENGTH)
    val link: String? = null,

    /** 조용한 시간이라 아직 보내지 않은 푸시가 있다. 아침에 보내고 지운다 ([duit.server.domain.subscription.service.SubscriptionDigestService]) */
    @Column(name = "push_pending", nullable = false)
    var pushPending: Boolean = false,

    // var: 있던 알람을 새 알람처럼 다시 올린다 ([raiseAgain])
    @CreatedDate
    var createdAt: LocalDateTime = LocalDateTime.now(),
) {
    init {
        val targets = listOfNotNull(event, jobPosting, volunteerProgram).size
        require(targets <= 1) { "Alarm 의 대상은 event, jobPosting, volunteerProgram 중 하나까지입니다 (현재 ${targets}개)" }
        require(targets == 1 || !title.isNullOrBlank()) { "대상이 없는 Alarm 은 title 이 있어야 합니다" }
    }

    /**
     * 같은 대상의 일이 다시 일어났다. 알림함 맨 위로, 안 읽음으로 올린다.
     * 글도 이번 것으로 바꾼다 (주지 않으면 지운다: 지난번 글이 남으면 이번 일과 맞지 않는다). 아직 보내지 않은 푸시는 이번 푸시가 대신한다.
     */
    fun raiseAgain(now: LocalDateTime, title: String? = null, body: String? = null) {
        createdAt = now
        isRead = false
        this.title = title
        this.body = body
        pushPending = false
    }

    companion object {
        const val SUBSCRIPTION_LABEL_LENGTH = 100
        const val TITLE_LENGTH = 100
        const val BODY_LENGTH = 300
        const val LINK_LENGTH = 200
    }
}
