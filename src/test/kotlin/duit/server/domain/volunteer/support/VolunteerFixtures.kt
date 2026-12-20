package duit.server.domain.volunteer.support

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.source.VolunteerDetail
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerSource
import java.time.LocalDate
import java.time.LocalTime

object VolunteerFixtures {
    val TODAY: LocalDate = LocalDate.now()

    fun v1365(
        id: String,
        title: String = "병동 환자 식사보조 봉사",
        organization: String = "테스트대학교병원",
        region: WorkRegion? = WorkRegion.SEOUL,
        sigungu: String? = "종로구",
        recruitStart: LocalDate? = TODAY.minusDays(1),
        recruitEnd: LocalDate? = TODAY.plusDays(10),
        activityStart: LocalDate? = TODAY.plusDays(14),
        activityEnd: LocalDate? = TODAY.plusDays(14),
        startTime: LocalTime? = LocalTime.of(9, 0),
        endTime: LocalTime? = LocalTime.of(12, 0),
        open: Boolean = true,
        adultAllowed: Boolean? = true,
        youthAllowed: Boolean? = false,
        serviceField: String? = "보건ㆍ의료 > 병원봉사",
        place: String? = "서울특별시 종로구 대학로 101",
    ) = VolunteerListing(
        source = VolunteerSource.V1365,
        sourceId = id,
        title = title,
        organizationName = organization,
        registrantName = organization,
        serviceField = serviceField,
        region = region,
        sigungu = sigungu,
        place = place,
        recruitStartDate = recruitStart,
        recruitEndDate = recruitEnd,
        activityStartDate = activityStart,
        activityEndDate = activityEnd,
        activityStartTime = startTime,
        activityEndTime = endTime,
        adultAllowed = adultAllowed,
        youthAllowed = youthAllowed,
        open = open,
        sourceUrl = "https://www.1365.go.kr/vols/P9210/partcptn/timeCptn.do?type=show&progrmRegistNo=$id",
    )

    fun vms(
        seq: String,
        title: String = "병동 환자 식사보조 봉사",
        organization: String = "테스트대학교병원",
        recruitStart: LocalDate? = TODAY.minusDays(2),
        open: Boolean = true,
        region: WorkRegion? = WorkRegion.SEOUL,
        sigungu: String? = null,
    ) = VolunteerListing(
        source = VolunteerSource.VMS,
        sourceId = seq,
        title = title,
        organizationName = organization,
        registrantName = organization,
        registrantCode = "C$seq",
        serviceField = "보건의료",
        region = region,
        sigungu = sigungu,
        recruitStartDate = recruitStart,
        recurring = true,
        recruitCount = 5,
        appliedCount = 1,
        youthAllowed = false,
        open = open,
        sourceUrl = "https://www.vms.or.kr/partspace/recruitView.do?seq=$seq",
    )

    fun detail(
        organization: String? = null,
        content: String = "병동 환자 식사 보조",
        requirements: String? = null,
        latitude: Double? = 37.5796,
        longitude: Double? = 126.9990,
        weekdays: String? = "1010100",
        recruitEnd: LocalDate? = TODAY.plusDays(10),
        region: WorkRegion = WorkRegion.SEOUL,
        sigungu: String = "종로구",
        address: String = "서울특별시 종로구 대학로 101",
    ) = VolunteerDetail(
        organizationName = organization,
        region = region,
        sigungu = sigungu,
        address = address,
        latitude = latitude,
        longitude = longitude,
        recruitStartDate = TODAY.minusDays(1),
        recruitEndDate = recruitEnd,
        activityStartDate = TODAY.plusDays(14),
        activityEndDate = TODAY.plusDays(14),
        activityStartTime = LocalTime.of(9, 0),
        activityEndTime = LocalTime.of(12, 0),
        weekdays = weekdays,
        recruitCount = 5,
        adultAllowed = true,
        youthAllowed = false,
        content = content,
        requirements = requirements,
        phone = "02-000-0000",
    )
}
