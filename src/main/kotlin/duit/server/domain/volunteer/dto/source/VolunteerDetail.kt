package duit.server.domain.volunteer.dto.source

import duit.server.domain.job.entity.WorkRegion
import java.time.LocalDate
import java.time.LocalTime

/**
 * 출처 상세(1365 상세 API, VMS 모집글 페이지)에서 읽은 값. 목록보다 정확한 값만 채운다.
 * 담당자 이름·이메일은 읽지 않는다.
 */
data class VolunteerDetail(
    val organizationName: String? = null,
    val serviceField: String? = null,
    val region: WorkRegion? = null,
    val sigungu: String? = null,
    val place: String? = null,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val recruitStartDate: LocalDate? = null,
    val recruitEndDate: LocalDate? = null,
    val activityStartDate: LocalDate? = null,
    val activityEndDate: LocalDate? = null,
    val activityStartTime: LocalTime? = null,
    val activityEndTime: LocalTime? = null,
    val weekdays: String? = null,
    val scheduleText: String? = null,
    val recurring: Boolean? = null,
    val online: Boolean? = null,
    val recruitCount: Int? = null,
    val appliedCount: Int? = null,
    val adultAllowed: Boolean? = null,
    val youthAllowed: Boolean? = null,
    val groupAllowed: Boolean? = null,
    val familyAllowed: Boolean? = null,
    val minAge: Int? = null,
    val maxAge: Int? = null,
    val gender: String? = null,
    val targetGroup: String? = null,
    val requirements: String? = null,
    val preTraining: String? = null,
    val content: String? = null,
    val contentTruncated: Boolean = false,
    val phone: String? = null,
    /** 상세 페이지가 모집 완료라고 표시했다 */
    val closed: Boolean = false,
)

/** 상세를 읽은 결과 */
sealed interface VolunteerDetailResult {
    data class Found(val detail: VolunteerDetail) : VolunteerDetailResult

    /** 출처에 상세가 없다 (1365 는 마감·삭제된 프로그램의 상세를 주지 않는다) */
    data object Missing : VolunteerDetailResult

    /** 일일 한도에 닿아 더 부를 수 없다 */
    data object QuotaExhausted : VolunteerDetailResult
}
