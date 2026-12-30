package duit.server.domain.alarm.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.alarm.dto.AlarmPaginationParam
import duit.server.domain.alarm.dto.AlarmResponse
import duit.server.domain.alarm.dto.AlarmResponseV2
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.entity.V1_INBOX_ALARM_TYPES
import duit.server.domain.alarm.entity.V2_INBOX_ALARM_TYPES
import duit.server.domain.alarm.entity.V2_VOLUNTEER_INBOX_ALARM_TYPES
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.bookmark.repository.BookmarkRepository
import duit.server.domain.common.dto.pagination.PageInfo
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.eventtype.service.EventTypeSnapshot
import duit.server.infrastructure.external.firebase.FCMService
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AlarmService(
    private val fcmService: FCMService,
    private val eventRepository: EventRepository,
    private val alarmRepository: AlarmRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val securityUtil: SecurityUtil,
    private val eventTypeCatalog: EventTypeCatalog,
) {

    /**
     * 알람 목록 조회 (V1) — 이벤트 알람만 반환.
     *
     * 채용/구독 알람(event IS NULL) 은 V2 엔드포인트(폴리모픽 응답)에서 노출.
     * 기존 V1 클라이언트의 응답 스키마가 event 필드를 non-null 로 가정하고, 나중에 더한 행사 알람 종류는 모르기 때문에 필터링.
     */
    fun getAlarms(param: AlarmPaginationParam): PageResponse<AlarmResponse> {
        val alarms = findInbox(param, V1_INBOX_ALARM_TYPES, saysTomorrow = true)
        val types = eventTypesOf(alarms.content)
        val alarmResponses = alarms.content.map { AlarmResponse.from(it, types) }

        return PageResponse(
            content = alarmResponses,
            pageInfo = PageInfo.from(alarms)
        )
    }

    /**
     * 알람 목록 조회 (V2) — 이벤트 + 채용 알람 모두 폴리모픽 응답으로 반환.
     *
     * 앱은 모르는 종류를 받으면 업데이트 안내를 띄우므로, 기본으로는 이미 배포된 앱이 아는 종류만 준다.
     * @param includeVolunteer 봉사 알람도 준다 (봉사 화면이 있는 앱)
     * @param includeAll 종류를 거르지 않는다 (모르는 종류를 title·body 로 보여 주는 앱)
     */
    fun getAlarmsV2(
        param: AlarmPaginationParam,
        includeVolunteer: Boolean = false,
        includeAll: Boolean = false,
    ): PageResponse<AlarmResponseV2> {
        val alarms = when {
            includeAll -> findInbox(param, AlarmType.entries.toSet())
            includeVolunteer -> findInbox(param, V2_VOLUNTEER_INBOX_ALARM_TYPES)
            else -> findInbox(param, V2_INBOX_ALARM_TYPES, saysTomorrow = true)
        }
        val types = eventTypesOf(alarms.content)
        return PageResponse(
            content = alarms.content.map { AlarmResponseV2.from(it, types) },
            pageInfo = PageInfo.from(alarms),
        )
    }

    /**
     * 알림함은 올라온 때 순이다. 다시 올린 알람([Alarm.raiseAgain])은 ID 가 그대로라 ID 순이면 옛 자리에 묻힌다.
     * @param saysTomorrow 봉사 화면이 생기기 전의 앱인지. 그런 앱은 행사의 모집 시작·마감을 늘 "내일" 이라고 적는다
     */
    private fun findInbox(param: AlarmPaginationParam, types: Set<AlarmType>, saysTomorrow: Boolean = false): Page<Alarm> {
        val page = param.toPageableUnsorted()
        val latestFirst = PageRequest.of(page.pageNumber, page.pageSize, Sort.by(param.sortDirection, "createdAt", "id"))
        return alarmRepository.findInbox(securityUtil.getCurrentUserId(), types, param.isRead, saysTomorrow, latestFirst)
    }

    /** 알람의 행사 유형 이름을 한 번에 찾는다 */
    private fun eventTypesOf(alarms: List<Alarm>): EventTypeSnapshot =
        eventTypeCatalog.snapshotContaining(alarms.mapNotNullTo(HashSet()) { it.event?.eventType })

    /**
     * 단일 알람 읽음 처리
     */
    @Transactional
    fun markAsRead(alarmId: Long) {
        val currentUserId = securityUtil.getCurrentUserId()
        val alarm = alarmRepository.findByUserIdAndId(currentUserId, alarmId)
            ?: throw IllegalArgumentException("알람을 찾을 수 없거나 권한이 없습니다")

        alarm.isRead = true
        alarmRepository.save(alarm)
    }

    /**
     * 전체 알람 읽음 처리
     */
    @Transactional
    fun markAllAsRead() {
        alarmRepository.markAllAsRead(securityUtil.getCurrentUserId())
    }

    /**
     * 단일 알람 삭제
     */
    @Transactional
    fun deleteAlarm(alarmId: Long) {
        val currentUserId = securityUtil.getCurrentUserId()
        val alarm = alarmRepository.findByUserIdAndId(currentUserId, alarmId)
            ?: throw IllegalArgumentException("알람을 찾을 수 없거나 권한이 없습니다")

        alarmRepository.delete(alarm)
    }

    /**
     * 알람 전체 삭제 (readOnly 파라미터로 읽은 것만/전체 선택)
     */
    @Transactional
    fun deleteAlarms(readOnly: Boolean) {
        val currentUserId = securityUtil.getCurrentUserId()

        if (readOnly) {
            alarmRepository.deleteByUserIdAndIsRead(currentUserId, true)
        } else {
            alarmRepository.deleteByUserId(currentUserId)
        }
    }

    /**
     * 행사 시작 하루 전 알람을 만들어 보낸다 (EventAlarmScheduler).
     * 모집 시작·마감은 마감 알림([duit.server.domain.deadline.service.DeadlineAlarmService])이 만든다
     */
    @Transactional
    fun createAlarms(alarmType: AlarmType, eventId: Long) {
        require(alarmType == AlarmType.EVENT_START) { "행사 시작 알림만 보낼 수 있습니다" }
        val event = eventRepository.findByIdOrNull(eventId) ?: return
        // 알림을 예약한 뒤 행사 기간을 지운 행사(공모전·서포터즈로 고친 경우)는 시작할 행사가 없다
        val startAt = event.startAt ?: return
        val eligibleUsers = bookmarkRepository.findEligibleUsersForAlarms(event.id!!).distinctBy { it.id }
        if (eligibleUsers.isEmpty()) {
            return
        }

        val newAlarmUsers = eligibleUsers.mapNotNull { user ->
            if (alarmRepository.existsByUserIdAndEventIdAndType(user.id!!, event.id!!, alarmType)) {
                return@mapNotNull null
            }

            try {
                val alarm = Alarm(
                    user = user,
                    event = event,
                    type = alarmType,
                )
                alarmRepository.save(alarm)
                user
            } catch (_: DataIntegrityViolationException) {
                null
            }
        }

        if (newAlarmUsers.isEmpty()) return

        val deviceTokens = newAlarmUsers.flatMap { user ->
            user.deviceTokens.map { it.token }
        }
        if (deviceTokens.isEmpty()) return

        fcmService.sendAlarms(
            deviceTokens = deviceTokens,
            title = "내일 북마크한 행사가 시작됩니다 ",
            body = "듀근 듀근 ☺️❤️ [${event.title}]가 내일 ${startAt.hour}시에 시작됩니다! ",
            data = mapOf(
                "type" to "event_start",
                "eventId" to event.id.toString(),
                "hostName" to event.hosts.first().name
            )
        )
    }
}
