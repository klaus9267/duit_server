package duit.server.domain.volunteer.dto.source

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.entity.VolunteerSource
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime

/**
 * 출처 목록 API 의 한 행. 출처마다 있는 값이 달라 대부분 null 일 수 있다.
 *
 * [open] 은 출처가 모집 중이라고 한 공고다. 실제 상태는 날짜와 함께 정한다 ([duit.server.domain.volunteer.entity.VolunteerPosting.deriveStatus]).
 */
data class VolunteerListing(
    val source: VolunteerSource,
    val sourceId: String,
    val title: String,
    val organizationName: String,
    val registrantName: String? = null,
    val registrantCode: String? = null,
    val serviceField: String? = null,
    val region: WorkRegion? = null,
    val districtCode: String? = null,
    val sigungu: String? = null,
    val place: String? = null,
    val address: String? = null,
    val recruitStartDate: LocalDate? = null,
    val recruitEndDate: LocalDate? = null,
    val activityStartDate: LocalDate? = null,
    val activityEndDate: LocalDate? = null,
    val activityStartTime: LocalTime? = null,
    val activityEndTime: LocalTime? = null,
    val recurring: Boolean? = null,
    val recruitCount: Int? = null,
    val appliedCount: Int? = null,
    val adultAllowed: Boolean? = null,
    val youthAllowed: Boolean? = null,
    val open: Boolean,
    val sourceUrl: String,
    /** VMS 봉사요청기관 코드 (센터 목록에서 주소를 찾는다) */
    val requestCode: String? = null,
) {
    /** 값이 바뀌었는지 비교하는 해시. 같으면 다시 쓰지 않는다 */
    val hash: String by lazy {
        MessageDigest.getInstance("SHA-256").digest(toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}

/** 목록 한 번의 결과. [complete] 가 false 면(일부 지역·페이지 실패) 목록에 없는 공고를 마감 처리하지 않는다 */
data class VolunteerListingBatch(
    val source: VolunteerSource,
    val listings: List<VolunteerListing>,
    val complete: Boolean,
)
