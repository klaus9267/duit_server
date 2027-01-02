package duit.server.domain.ward.entity

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.service.DefaultDutyTypes
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.io.Serializable
import java.time.LocalDate
import java.time.LocalDateTime

/** 병동의 한 달 근무표. 사진은 폰에서만 읽고 지우므로 서버에는 읽은 글자만 있다. 같은 달을 다시 올리면 바뀐다 */
@Entity
@Table(
    name = "ward_rosters",
    uniqueConstraints = [UniqueConstraint(name = "uk_ward_rosters_ward_month", columnNames = ["ward_id", "month_start"])],
    indexes = [Index(name = "idx_ward_rosters_uploader", columnList = "uploader_id")],
)
class WardRoster(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val ward: Ward,

    /** 그 달의 1일 */
    @Column(nullable = false, updatable = false)
    val monthStart: LocalDate,

    /** 이 근무표의 글자가 뜻하는 근무. 올린 사람이 쓰는 근무 종류의 ID 로 찾는다 */
    @Convert(converter = RosterTypesConverter::class)
    @Column(nullable = false, columnDefinition = "TEXT")
    var types: Map<String, DutyTypeDetail>,

    /** 마지막으로 올린 사람. 탈퇴했으면 null */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploader_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var uploader: User?,

    @Column(nullable = false)
    var uploadedAt: LocalDateTime,
) {
    /** 고치지 않은 기본 종류는 [types] 에 없을 수 있다 */
    fun typeOf(typeId: String): DutyTypeDetail? = if (typeId == LEAVE_ID) LEAVE else types[typeId] ?: DefaultDutyTypes[typeId]

    fun withoutReasons(duties: List<String?>): List<String?> = duties.map { it?.let(::withoutReason) }

    /** 왜 쉬는지 알 수 없는 종류로 바꾼다. 반차처럼 하루의 일부만 쉬는 것은 연차에서 빠지는 것이라 그대로 둔다 */
    private fun withoutReason(typeId: String): String {
        val type = typeOf(typeId) ?: return typeId
        return when {
            type.kind == DutyKind.LEAVE && type.leaveQuarters !in 1..3 -> LEAVE_ID
            type.kind == DutyKind.OFF && typeId !in DefaultDutyTypes.ids -> DefaultDutyTypes.OFF_ID
            else -> typeId
        }
    }

    companion object {
        /** 무슨 휴가인지 지운 휴가. 사람이 쓰는 종류의 ID 와 겹치지 않게 영문·숫자가 아닌 글자를 넣는다 */
        const val LEAVE_ID = "~leave"
        private val LEAVE = DutyTypeDetail("휴", "휴가", DutyKind.LEAVE)
    }
}

@Converter
class RosterTypesConverter : AttributeConverter<Map<String, DutyTypeDetail>, String> {

    override fun convertToDatabaseColumn(attribute: Map<String, DutyTypeDetail>): String = MAPPER.writeValueAsString(attribute)

    override fun convertToEntityAttribute(dbData: String): Map<String, DutyTypeDetail> = MAPPER.readValue(dbData)

    companion object {
        // 배포하는 동안 새 버전 서버가 더한 칸을 이전 버전 서버가 읽을 수 있다
        private val MAPPER = jacksonObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
    }
}

/** 근무표에서 한 사람의 줄 */
@Entity
@Table(
    name = "ward_roster_rows",
    uniqueConstraints = [UniqueConstraint(name = "uk_ward_roster_rows_roster_person", columnNames = ["roster_id", "person_id"])],
    indexes = [Index(name = "idx_ward_roster_rows_person", columnList = "person_id")],
)
class WardRosterRow(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "roster_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val roster: WardRoster,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "person_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val person: WardPerson,

    duties: List<String?>,
) {
    /** 1일부터의 근무 종류 ID ([WardRoster.typeOf]). 비어 있는 날은 null. 들어오지 않은 사람의 줄에는 왜 쉬는지 남기지 않는다 */
    @Convert(converter = RosterDutiesConverter::class)
    @Column(nullable = false, length = RosterDutiesConverter.LENGTH)
    var duties: List<String?> = if (person.member == null) roster.withoutReasons(duties) else duties
        protected set

    /** 이 사람으로 들어와 있던 회원이 병동을 떠났다 */
    fun forgetReasons() {
        duties = roster.withoutReasons(duties)
    }

    /** 근무가 적힌 날의 수 */
    val dutyCount: Int
        get() = duties.count { it != null }
}

/** 한 달 근무를 `D,D,,O` 처럼 이어 한 칸에 저장한다 */
@Converter
class RosterDutiesConverter : AttributeConverter<List<String?>, String> {

    override fun convertToDatabaseColumn(attribute: List<String?>): String = attribute.joinToString(",") { it.orEmpty() }

    override fun convertToEntityAttribute(dbData: String): List<String?> = dbData.split(',').map { it.ifEmpty { null } }

    companion object {
        /** 16자까지인 ID 31개와 쉼표 */
        const val LENGTH = 31 * 17
    }
}

/**
 * 회원의 한 달 달력을 병동 근무표에 맞춰야 한다는 표시. 맞추고 나면 지운다.
 * 맞추다가 서버가 꺼지거나 실패해도 남아 있어 나중에 이어서 한다 ([duit.server.domain.ward.service.WardRosterFiller])
 */
@Entity
@Table(name = "ward_roster_fills", indexes = [Index(name = "idx_ward_roster_fills_requested", columnList = "requested_at")])
class WardRosterFill(
    @EmbeddedId
    val id: WardRosterFillId,

    @MapsId("userId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false)
    val requestedAt: LocalDateTime,

    /** 다시 남길 때마다 하나씩 는다. 요청이 한꺼번에 오면 [requestedAt] 은 같을 수 있어 이 값으로 구분한다 */
    @Column(nullable = false)
    val requestCount: Int,
)

@Embeddable
data class WardRosterFillId(
    val userId: Long,
    val monthStart: LocalDate,
) : Serializable
