package duit.server.domain.duty.entity

import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.entity.SyncedRow
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import java.io.Serializable
import java.time.LocalDate

/** 한 사람의 하루 근무. 날짜는 근무를 시작한 날이라 나이트는 시작한 날에 붙는다 */
@Entity
@Table(
    name = "duty_days",
    indexes = [Index(name = "idx_duty_days_user_revision", columnList = "user_id, revision")],
)
class DutyDay(
    @EmbeddedId
    private val id: DutyDayId,

    user: User,

    @Embedded
    var detail: DutyDayDetail = DutyDayDetail(),
) : SyncedRow<DutyDayId>(user) {

    /** 병동 근무표에 적힌 내 근무. [DutyDayDetail.typeId] 와 같으면 근무표를 따르는 날이고, 다르면 내가 따로 고친 날이다 */
    @Column(length = DutyType.ID_LENGTH)
    var rosterTypeId: String? = null
        protected set

    /** [rosterTypeId] 를 적은 병동. 나온 병동일 수도 있다 */
    var rosterWardId: Long? = null
        protected set

    val date: LocalDate
        get() = id.dutyDate

    override val collection: String
        get() = COLLECTION

    override val key: String
        get() = date.toString()

    override fun getId(): DutyDayId = id

    /** 병동 근무표를 옮긴다. 내가 따로 고친 날은 고친 그대로 둔다. @return 달력의 근무가 바뀌었는지 */
    fun followRoster(typeId: String?, wardId: Long?): Boolean {
        val following = detail.typeId == rosterTypeId
        rosterTypeId = typeId
        rosterWardId = wardId
        if (!following || detail.typeId == typeId) return false
        detail = detail.copy(typeId = typeId)
        return true
    }

    companion object {
        const val COLLECTION = "dutyDays"
    }
}

@Embeddable
data class DutyDayId(
    val userId: Long,
    val dutyDate: LocalDate,
) : Serializable

/** 하루의 근무와 그날 적은 것. 앱과 주고받는 값이기도 하다. 급여는 폰에서만 계산하므로 금액은 받지 않는다 */
@Embeddable
data class DutyDayDetail(
    /** 근무 종류 ([DutyType] 의 ID). 근무를 아직 정하지 않고 희망 오프만 낸 날은 null */
    @Column(length = DutyType.ID_LENGTH)
    val typeId: String? = null,

    /** 근무를 더 한 시간. null 은 아직 적지 않은 것이고 0 은 제때 퇴근한 것이다 */
    val overtimeMinutes: Int? = null,

    /** 식사를 못 했다 */
    @Column(nullable = false)
    val mealSkipped: Boolean = false,

    /** 희망 오프를 낸 날 */
    @Column(nullable = false)
    val wishedOff: Boolean = false,

    /** 대기하다 불려 나간 시간 */
    @Convert(converter = CallOutsConverter::class)
    @Column(length = CallOutsConverter.LENGTH)
    val callOuts: List<CallOut> = emptyList(),
) : SyncValue {

    override fun requireValid() {
        typeId?.let(DutyType::requireValidId)
        require(overtimeMinutes == null || overtimeMinutes in 0..MINUTES_PER_DAY) { "overtimeMinutes 는 0~${MINUTES_PER_DAY}이어야 합니다" }
        require(callOuts.size <= MAX_CALL_OUTS) { "callOuts 는 하루에 ${MAX_CALL_OUTS}개까지입니다" }
        callOuts.forEach(CallOut::requireValid)
    }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val MAX_CALL_OUTS = 10
    }
}

/** 불려 나간 시간. 근무 날짜 0시부터 센 분이라 자정을 넘기면 1,440보다 크다 */
data class CallOut(val startMinute: Int, val endMinute: Int) {

    fun requireValid() = require(startMinute in 0 until endMinute && endMinute <= MAX_MINUTE) {
        "callOuts 의 시각은 0~${MAX_MINUTE}이고 끝이 시작보다 뒤여야 합니다"
    }

    companion object {
        /** 대기는 다음 날까지 이어진다 */
        const val MAX_MINUTE = 2 * DutyDayDetail.MINUTES_PER_DAY
    }
}

/** 불려 나간 시간들을 `1130-1210,1300-1390` 처럼 이어 한 칸에 저장한다. 없으면 NULL */
@Converter
class CallOutsConverter : AttributeConverter<List<CallOut>, String?> {

    override fun convertToDatabaseColumn(attribute: List<CallOut>?): String? =
        attribute?.takeIf { it.isNotEmpty() }?.joinToString(",") { "${it.startMinute}-${it.endMinute}" }

    override fun convertToEntityAttribute(dbData: String?): List<CallOut> =
        dbData?.split(',').orEmpty().map { text ->
            val (start, end) = text.split('-').map(String::toInt)
            CallOut(start, end)
        }

    companion object {
        /** `2880-2880,` 이 [DutyDayDetail.MAX_CALL_OUTS] 개 */
        const val LENGTH = 100
    }
}
