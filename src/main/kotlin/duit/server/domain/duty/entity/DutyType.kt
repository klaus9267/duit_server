package duit.server.domain.duty.entity

import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.entity.SyncedRow
import duit.server.domain.sync.entity.requireAppName
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import java.io.Serializable

/**
 * 한 사람이 쓰는 근무 종류. 근무표의 글자와 시간은 병동마다 달라 사람마다 따로 둔다.
 * 글자를 바꿔도 지난 근무표가 그대로 이어지게 하루의 근무([DutyDay])는 글자가 아니라 ID 를 가리킨다
 */
@Entity
@Table(
    name = "duty_types",
    indexes = [Index(name = "idx_duty_types_user_revision", columnList = "user_id, revision")],
)
class DutyType(
    @EmbeddedId
    private val id: DutyTypeId,

    user: User,

    @Embedded
    var detail: DutyTypeDetail = DutyTypeDetail(),
) : SyncedRow<DutyTypeId>(user) {

    override val collection: String
        get() = COLLECTION

    override val key: String
        get() = id.typeId

    override fun getId(): DutyTypeId = id

    companion object {
        const val COLLECTION = "dutyTypes"
        const val ID_LENGTH = 16
        private val ID_FORMAT = Regex("[A-Za-z0-9]{1,$ID_LENGTH}")

        fun requireValidId(typeId: String) =
            require(ID_FORMAT.matches(typeId)) { "근무 종류 ID 는 영문·숫자 1~${ID_LENGTH}자여야 합니다" }
    }
}

@Embeddable
data class DutyTypeId(
    val userId: Long,

    @Column(length = DutyType.ID_LENGTH)
    val typeId: String,
) : Serializable

/** 근무 종류의 내용. 앱과 주고받는 값이기도 하다. 하루 대기 수당처럼 금액인 것은 폰에만 둔다 */
@Embeddable
data class DutyTypeDetail(
    /** 달력 칸에 보이는 글자 */
    @Column(nullable = false, length = LETTER_LENGTH)
    val letter: String = "",

    @Column(nullable = false, length = NAME_LENGTH)
    val name: String = "",

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    val kind: DutyKind = DutyKind.UNKNOWN,

    /** 시작 시각 (0시부터 센 분). 시간이 없는 종류면 null */
    val startMinute: Int? = null,

    /** 끝나는 시각. 시작보다 이르면 다음 날이다 */
    val endMinute: Int? = null,

    /** 연차에서 빠지는 양을 4분의 1일로 센 수. 하루 4, 반차 2, 반반차 1 */
    @Column(nullable = false)
    val leaveQuarters: Int = 0,

    /** 한 달 나이트가 이 수를 넘으면 생기는 휴가. 수면휴가가 아니면 null */
    val sleepLeaveNights: Int? = null,

    /** 응급 오프. 오프와 따로 센다 */
    @Column(nullable = false)
    val emergencyOff: Boolean = false,

    /** 대기한 시간을 모두 근무로 센다. false 면 불려 나간 시간만 센다 */
    @Column(nullable = false)
    val countsWholeStandby: Boolean = false,

    /** 더 쓰지 않아 목록에서 뺐다. 지난 근무표에는 그대로 보인다 */
    @Column(nullable = false)
    val archived: Boolean = false,

    @Column(nullable = false)
    val sortOrder: Int = 0,

    /** 본인이 고른 색의 이름. 근무의 뜻([kind])을 따르는 색이면 null. 남에게는 보여 주지 않는다 */
    @Column(length = COLOR_LENGTH)
    val color: String? = null,
) : SyncValue {

    override fun requireValid() {
        require(letter.isNotBlank() && letter.length <= LETTER_LENGTH) { "letter 는 1~${LETTER_LENGTH}자여야 합니다" }
        require(name.isNotBlank() && name.length <= NAME_LENGTH) { "name 은 1~${NAME_LENGTH}자여야 합니다" }
        require((startMinute == null) == (endMinute == null)) { "startMinute 와 endMinute 는 함께 있어야 합니다" }
        require(listOfNotNull(startMinute, endMinute).all { it in 0 until DutyDayDetail.MINUTES_PER_DAY }) {
            "startMinute 와 endMinute 는 0~${DutyDayDetail.MINUTES_PER_DAY - 1}이어야 합니다"
        }
        require(startMinute == null || startMinute != endMinute) { "시작과 끝이 같을 수 없습니다" }
        require(leaveQuarters in 0..4) { "leaveQuarters 는 0~4여야 합니다" }
        require(sleepLeaveNights == null || sleepLeaveNights in 1..31) { "sleepLeaveNights 는 1~31이어야 합니다" }
        requireAppName("color", color)
    }

    companion object {
        /** 앱은 3자까지 받는다. 이모지 하나가 여러 자로 세지는 것까지 받아 준다 */
        const val LETTER_LENGTH = 16

        /** 앱은 12자까지 받는다 */
        const val NAME_LENGTH = 50

        const val COLOR_LENGTH = 32
    }
}
