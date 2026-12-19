package duit.server.domain.event.entity

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.bookmark.entity.Bookmark
import duit.server.domain.event.dto.EventUpdateRequest
import duit.server.domain.host.entity.Host
import duit.server.domain.view.entity.View
import jakarta.persistence.*
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "events", indexes = [
        Index(name = "idx_status_id", columnList = "status, id DESC"),
        Index(name = "idx_status_start_at_asc_id", columnList = "status, start_at ASC, id DESC"),
        Index(name = "idx_status_start_at_desc_id", columnList = "status, start_at DESC, id DESC"),
        Index(name = "idx_status_recruitment_asc_id", columnList = "status, recruitment_end_at ASC, id DESC"),
        Index(name = "idx_status_recruitment_desc_id", columnList = "status, recruitment_end_at DESC, id DESC"),

        Index(name = "idx_status_group_id", columnList = "status_group, id DESC"),
        Index(name = "idx_status_group_start_at_asc_id", columnList = "status_group, start_at ASC, id DESC"),
        Index(name = "idx_status_group_start_at_desc_id", columnList = "status_group, start_at DESC, id DESC"),
        Index(
            name = "idx_status_group_recruitment_asc_id",
            columnList = "status_group, recruitment_end_at ASC, id DESC"
        ),
        Index(
            name = "idx_status_group_recruitment_desc_id",
            columnList = "status_group, recruitment_end_at DESC, id DESC"
        ),
    ]
)
class Event(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
    var title: String,
    // 공모전·서포터즈처럼 행사 기간 없이 모집 기간만 있는 행사는 null (모집 마감이 행사 종료를 대신한다)
    var startAt: LocalDateTime?,
    var endAt: LocalDateTime?,
    var recruitmentStartAt: LocalDateTime?,
    var recruitmentEndAt: LocalDateTime?,
    @Column(columnDefinition = "TEXT")
    var uri: String,
    @Column(columnDefinition = "TEXT")
    var thumbnail: String?,
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: EventStatus = EventStatus.PENDING,

    @Enumerated(EnumType.STRING)
    var statusGroup: EventStatusGroup = EventStatusGroup.PENDING,

    // 행사 유형 코드 (event_types.code 외래키). 이름과 옛 앱에 보낼 유형은 EventTypeCatalog 에서 찾는다
    @Column(name = "event_type", nullable = false, length = 30)
    var eventType: String,

    // var 필수: val 이면 Spring Data auditing 이 primary constructor 로 재인스턴스화를 시도하는데,
    // 생성자 파라미터 hosts 는 영속 프로퍼티가 아니어서 "Required property hosts not found" 로 실패한다
    @CreatedDate
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    var updatedAt: LocalDateTime = LocalDateTime.now(),

    hosts: List<Host>,

    @OneToMany(mappedBy = "event", cascade = [CascadeType.ALL], orphanRemoval = true)
    val bookmarks: List<Bookmark> = emptyList(),

    @OneToMany(mappedBy = "event", cascade = [CascadeType.ALL], orphanRemoval = true)
    val alarms: List<Alarm> = emptyList()
) {
    @OneToOne(mappedBy = "event", cascade = [CascadeType.ALL], orphanRemoval = true)
    var view: View = View(event = this)

    @OneToMany(mappedBy = "event", cascade = [CascadeType.ALL], orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private val eventHosts: MutableList<EventHost> = mutableListOf()

    val hosts: List<Host>
        get() = eventHosts.sortedBy { it.sortOrder }.map { it.host }

    init {
        replaceHosts(hosts)
    }

    fun replaceHosts(newHosts: List<Host>) {
        val orderedHosts = newHosts.distinctBy { it.identity() }
        require(orderedHosts.isNotEmpty()) { "주최는 최소 1개 이상이어야 합니다" }

        val keptIdentities = orderedHosts.map { it.identity() }.toSet()
        eventHosts.removeIf { it.host.identity() !in keptIdentities }

        orderedHosts.forEachIndexed { index, host ->
            eventHosts.find { it.host.identity() == host.identity() }
                ?.let { it.sortOrder = index }
                ?: eventHosts.add(EventHost(event = this, host = host, sortOrder = index))
        }
    }

    private fun Host.identity(): Any = id ?: this

    fun update(updateRequest: EventUpdateRequest, eventType: String, thumbnailUrl: String?, hosts: List<Host>) {
        title = updateRequest.title
        startAt = updateRequest.startAt
        endAt = updateRequest.endAt
        recruitmentStartAt = updateRequest.recruitmentStartAt
        recruitmentEndAt = updateRequest.recruitmentEndAt
        uri = updateRequest.uri
        this.eventType = eventType
        replaceHosts(hosts)
        thumbnail = thumbnailUrl
    }

    fun updateStatus(time: LocalDateTime) {
        status = when {
            // 1. 이미 종료됨
            isFinished(time) -> EventStatus.FINISHED

            // 2. 행사 진행 중
            isActive(time) -> EventStatus.ACTIVE

            // 3. 모집 없이 행사 대기, 4. 모집 기간 지남
            isEventWaiting(time) -> EventStatus.EVENT_WAITING

            // 5. 모집 중
            isRecruiting(time) -> EventStatus.RECRUITING

            // 6. 모집 대기
            isRecruitmentWaiting(time) -> EventStatus.RECRUITMENT_WAITING

            else -> error("잘못된 행사 상태: startAt=$startAt, endAt=$endAt, recruitmentStartAt=$recruitmentStartAt, recruitmentEndAt=$recruitmentEndAt, time=$time")
        }

        statusGroup = when (status) {
            EventStatus.PENDING -> EventStatusGroup.PENDING
            EventStatus.FINISHED -> EventStatusGroup.FINISHED
            else -> EventStatusGroup.ACTIVE
        }
    }

    // 행사 기간이 없으면 모집 마감 시각에 끝난다 (행사 기간이 있을 때 모집 마감 시각에 EVENT_WAITING 으로 넘어가는 것과 같은 경계)
    private fun isFinished(time: LocalDateTime): Boolean =
        startAt?.let { time > (endAt ?: it) }
            ?: recruitmentEndAt?.let { time >= it }
            ?: false

    private fun isActive(time: LocalDateTime): Boolean =
        startAt?.let { time in it..(endAt ?: it) } ?: false

    private fun isEventWaiting(time: LocalDateTime): Boolean =
        startAt != null && (
            (recruitmentStartAt == null && recruitmentEndAt == null) ||
                recruitmentEndAt?.let { it <= time } ?: false
        )

    private fun isRecruiting(time: LocalDateTime): Boolean {
        val start = recruitmentStartAt
        val end = recruitmentEndAt

        return when {
            // 시작/종료일 모두 있는 경우
            start != null && end != null -> time in start..end
            // 종료일만 있는 경우 (오늘부터 종료일까지 모집)
            start == null && end != null -> time <= end
            // 시작일만 있는 경우 (시작일부터 행사 전까지 모집, 행사 기간이 없으면 마감 없이 모집)
            start != null -> time >= start && startAt?.let { time < it } ?: true
            else -> false
        }
    }

    private fun isRecruitmentWaiting(time: LocalDateTime): Boolean =
        recruitmentStartAt?.let { it >= time } ?: false
}