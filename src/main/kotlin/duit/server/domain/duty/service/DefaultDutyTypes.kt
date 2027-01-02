package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyTypeDetail

/**
 * 처음부터 있는 근무 종류. 앱은 고치지 않은 기본 종류를 보내지 않으므로, 남에게 보여 주거나 읽을 때 서버가 이 값으로 채운다.
 * 앱의 기본값과 같아야 한다 (rules/duty-space.md). 배포한 앱이 쓰는 값이라 바꾸지 않는다
 */
object DefaultDutyTypes {

    const val OFF_ID = "O"

    private val TYPES: Map<String, DutyTypeDetail> = mapOf(
        "D" to DutyTypeDetail("D", "데이", DutyKind.DAY, startMinute = 7 * 60, endMinute = 15 * 60),
        "E" to DutyTypeDetail("E", "이브닝", DutyKind.EVENING, startMinute = 15 * 60, endMinute = 23 * 60),
        "N" to DutyTypeDetail("N", "나이트", DutyKind.NIGHT, startMinute = 23 * 60, endMinute = 7 * 60),
        "T" to DutyTypeDetail("교", "교육", DutyKind.EDUCATION, startMinute = 9 * 60, endMinute = 17 * 60),
        OFF_ID to DutyTypeDetail("O", "오프", DutyKind.OFF),
        "em" to DutyTypeDetail("응", "응급 오프", DutyKind.OFF, emergencyOff = true),
        "V" to DutyTypeDetail("연", "연차", DutyKind.LEAVE, leaveQuarters = 4),
        "hf" to DutyTypeDetail("반", "반차", DutyKind.LEAVE, leaveQuarters = 2),
        "sl" to DutyTypeDetail("수", "수면휴가", DutyKind.LEAVE),
        "sk" to DutyTypeDetail("병", "병가", DutyKind.LEAVE),
    )

    val ids: Set<String> = TYPES.keys

    operator fun get(typeId: String): DutyTypeDetail? = TYPES[typeId]
}
