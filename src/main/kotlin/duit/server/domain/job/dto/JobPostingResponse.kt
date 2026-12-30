package duit.server.domain.job.dto

import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SourceType
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate
import java.time.LocalDateTime

@Schema(description = "채용공고 응답")
data class JobPostingResponse(
    @Schema(description = "채용공고 ID", example = "1")
    val id: Long,

    @Schema(
        description = "출처 공고 식별자. 고용24는 구인인증번호, 잡알리오는 `ALIO-{채용공시일련번호}`, 병원 채용 페이지는 `HOSP-{24자리 16진수}`",
        example = "K123456",
    )
    val wantedAuthNo: String,

    @Schema(
        description = "수집 출처. 고용24 공고만 고용24 상세 페이지로 연결하고, 그 밖의 출처는 dtlRecrContUrl 로 원문을 연다",
        example = "WORK24",
    )
    val sourceType: SourceType,

    @Schema(description = "공고 활성 여부", example = "true")
    val isActive: Boolean,

    @Schema(description = "기업 정보")
    val company: JobCompanyResponse?,

    @Schema(description = "모집직종명", example = "간호사")
    val jobsNm: String?,

    @Schema(description = "구인제목", example = "병동 간호사 모집")
    val wantedTitle: String?,

    @Schema(description = "관련 직종명", example = "간호조무사")
    val relJobsNm: String?,

    @Schema(description = "직무내용")
    val jobCont: String?,

    @Schema(description = "접수마감일 원문", example = "2026-04-30")
    val receiptCloseDt: String?,

    @Schema(description = "고용형태명", example = "기간의 정함이 없는 근로계약")
    val empTpNm: String?,

    @Schema(description = "모집인원", example = "2명")
    val collectPsncnt: String?,

    @Schema(description = "임금조건명", example = "연봉 5,000만원 이상")
    val salTpNm: String?,

    @Schema(description = "정렬용 환산 연간 최소 급여(원)", example = "50000000")
    val salaryMin: Long?,

    @Schema(description = "경력조건명", example = "경력")
    val enterTpNm: String?,

    @Schema(description = "학력명", example = "학사")
    val eduNm: String?,

    @Schema(description = "외국어 요구사항")
    val forLang: String?,

    @Schema(description = "전공 요건")
    val major: String?,

    @Schema(description = "자격면허 요건")
    val certificate: String?,

    @Schema(description = "병역특례 채용 희망 조건")
    val mltsvcExcHope: String?,

    @Schema(description = "컴퓨터 활용 능력 요건")
    val compAbl: String?,

    @Schema(description = "우대조건")
    val pfCond: String?,

    @Schema(description = "기타 우대조건")
    val etcPfCond: String?,

    @Schema(description = "전형방법")
    val selMthd: String?,

    @Schema(description = "접수방법")
    val rcptMthd: String?,

    @Schema(description = "제출서류 준비물")
    val submitDoc: String?,

    @Schema(description = "기타 안내")
    val etcHopeCont: String?,

    @Schema(description = "근무예정지 원문", example = "서울특별시 강남구")
    val workRegion: String?,

    @Schema(description = "인근 전철역")
    val nearLine: String?,

    @Schema(description = "근무시간/형태")
    val workdayWorkhrCont: String?,

    @Schema(description = "4대 보험 및 연금 정보")
    val fourIns: String?,

    @Schema(description = "퇴직금 정보")
    val retirepay: String?,

    @Schema(description = "기타 복리후생")
    val etcWelfare: String?,

    @Schema(description = "장애인 편의시설")
    val disableCvntl: String?,

    @Schema(description = "회사소개 첨부파일 URL")
    val attachFileUrl: String?,

    @Schema(description = "제출서류 양식 첨부파일 URL 목록")
    val corpAttachList: List<String>,

    @Schema(description = "검색 키워드 목록")
    val keywordList: List<String>,

    @Schema(description = "상세모집내용 URL. 잡알리오 공고는 잡알리오 공고 페이지, 병원 채용 페이지 공고는 병원 사이트의 공고 본문")
    val dtlRecrContUrl: String?,

    @Schema(description = "고용24 직종코드. 다른 출처 공고는 null", example = "304000")
    val jobsCd: String?,

    @Schema(description = "최소학력코드", example = "05")
    val minEdubgIcd: String?,

    @Schema(description = "최대학력코드", example = "07")
    val maxEdubgIcd: String?,

    @Schema(
        description = "근무지역코드. 고용24는 시군구 코드, 잡알리오는 지역 코드 목록(쉼표 구분, 예: R3010,R3014), 병원 채용 페이지는 시도 코드 2자리(예: 11)",
        example = "11680",
    )
    val regionCd: String?,

    @Schema(description = "고용형태코드. 고용24는 고용형태 코드, 잡알리오는 고용유형 코드 목록(쉼표 구분, 예: R1010,R1040)", example = "10")
    val empTpCd: String?,

    @Schema(description = "경력조건코드", example = "E")
    val enterTpCd: String?,

    @Schema(description = "임금형태코드", example = "Y")
    val salTpCd: String?,

    @Schema(description = "근무지 지하철 지역코드")
    val staAreaRegionCd: String?,

    @Schema(description = "근무지 지하철 호선코드")
    val lineCd: String?,

    @Schema(description = "근무지 지하철역코드")
    val staNmCd: String?,

    @Schema(description = "근무지 지하철역 출구번호")
    val exitNoCd: String?,

    @Schema(description = "근무지 지하철역 출구거리코드")
    val walkDistCd: String?,

    @Schema(description = "채용 담당 부서")
    val empChargerDpt: String?,

    @Schema(description = "채용 문의 전화번호")
    val contactTelno: String?,

    @Schema(description = "채용 문의 팩스번호")
    val chargerFaxNo: String?,

    @Schema(
        description = """기관 종류. 목록의 facilityTypes 필터와 같은 기준이다. 새로 배포한 직후 아직 정하지 못한 공고는 null
- HOSPITAL: 병원·의원
- CARE_HOSPITAL: 요양병원
- CARE_FACILITY: 요양원·복지시설
- OTHER: 그 외""",
        example = "HOSPITAL",
    )
    val facilityType: FacilityType?,

    @Schema(description = "현재 사용자의 북마크 여부", example = "false")
    val isBookmarked: Boolean,

    @Schema(description = "출처 공고 등록 시각 (잡알리오는 공고 시작일, 병원 채용 페이지는 게시일)", example = "2026-04-16T00:00:00")
    val postedAt: LocalDateTime,

    @Schema(
        description = "postedAt 이 추정값인지. 병원 채용 페이지에 등록일도 접수 시작일도 없어 처음 본 날을 넣었으면 true 이고, 실제로는 더 오래된 공고일 수 있다. 새로 올라온 공고만 모아 보일 때 뺀다",
        example = "false",
    )
    val postedAtEstimated: Boolean,

    @Schema(
        description = "접수를 시작하는 날. 모르면 null (지금은 병원 채용 페이지 공고만 알 수 있다)",
        example = "2026-04-20",
        nullable = true,
    )
    val applicationStartOn: LocalDate?,

    @Schema(description = "정렬용 접수 마감 시각. 채용시까지/상시 공고는 null", example = "2026-04-30T00:00:00")
    val expiresAt: LocalDateTime?,

    @Schema(description = "생성 시각", example = "2026-04-16T10:00:00")
    val createdAt: LocalDateTime,

    @Schema(description = "수정 시각", example = "2026-04-16T10:30:00")
    val updatedAt: LocalDateTime,

    @Schema(
        description = "기준 위치(latitude·longitude)에서 근무지까지 거리(km). 0.1km 단위로 내림. 기준 위치가 없으면 null",
        example = "1.2"
    )
    val distanceKm: Double? = null,

    @Schema(
        description = "이 공고가 아직 진행 중인 것을 마지막으로 확인한 시각 (출처의 공고를 마지막으로 빠짐없이 읽은 때). " +
            "내려간 공고이거나 아직 확인한 적이 없으면 null. 상세 조회에서만 준다 (목록·알림에서는 늘 null)",
        example = "2026-04-16T10:30:00",
        nullable = true,
    )
    val checkedAt: LocalDateTime? = null,

    @Schema(description = "공고 글에서 읽은 전형 일정. 읽은 날짜가 없으면 null. 상세 조회에서만 준다", nullable = true)
    val selectionSchedule: SelectionScheduleResponse? = null,
) {
    companion object {
        fun from(
            jobPosting: JobPosting,
            isBookmarked: Boolean = false,
            isCompanyBookmarked: Boolean = false,
            distanceKm: Double? = null,
            checkedAt: LocalDateTime? = null,
            selectionSchedule: SelectionScheduleResponse? = null,
        ) = JobPostingResponse(
            id = jobPosting.id!!,
            wantedAuthNo = jobPosting.wantedAuthNo,
            sourceType = jobPosting.sourceType,
            isActive = jobPosting.isActive,
            company = jobPosting.company?.let { JobCompanyResponse.from(it, isBookmarked = isCompanyBookmarked) },
            jobsNm = jobPosting.jobsNm,
            wantedTitle = jobPosting.wantedTitle,
            relJobsNm = jobPosting.relJobsNm,
            jobCont = jobPosting.jobCont,
            receiptCloseDt = jobPosting.receiptCloseDt,
            empTpNm = jobPosting.empTpNm,
            collectPsncnt = jobPosting.collectPsncnt,
            salTpNm = jobPosting.salTpNm,
            salaryMin = jobPosting.salaryMin,
            enterTpNm = jobPosting.enterTpNm,
            eduNm = jobPosting.eduNm,
            forLang = jobPosting.forLang,
            major = jobPosting.major,
            certificate = jobPosting.certificate,
            mltsvcExcHope = jobPosting.mltsvcExcHope,
            compAbl = jobPosting.compAbl,
            pfCond = jobPosting.pfCond,
            etcPfCond = jobPosting.etcPfCond,
            selMthd = jobPosting.selMthd,
            rcptMthd = jobPosting.rcptMthd,
            submitDoc = jobPosting.submitDoc,
            etcHopeCont = jobPosting.etcHopeCont,
            workRegion = jobPosting.workRegion,
            nearLine = jobPosting.nearLine,
            workdayWorkhrCont = jobPosting.workdayWorkhrCont,
            fourIns = jobPosting.fourIns,
            retirepay = jobPosting.retirepay,
            etcWelfare = jobPosting.etcWelfare,
            disableCvntl = jobPosting.disableCvntl,
            attachFileUrl = jobPosting.attachFileUrl,
            corpAttachList = jobPosting.corpAttachList.toList(),
            keywordList = jobPosting.keywordList.toList(),
            dtlRecrContUrl = jobPosting.dtlRecrContUrl,
            jobsCd = jobPosting.jobsCd,
            minEdubgIcd = jobPosting.minEdubgIcd,
            maxEdubgIcd = jobPosting.maxEdubgIcd,
            regionCd = jobPosting.regionCd,
            empTpCd = jobPosting.empTpCd,
            enterTpCd = jobPosting.enterTpCd,
            salTpCd = jobPosting.salTpCd,
            staAreaRegionCd = jobPosting.staAreaRegionCd,
            lineCd = jobPosting.lineCd,
            staNmCd = jobPosting.staNmCd,
            exitNoCd = jobPosting.exitNoCd,
            walkDistCd = jobPosting.walkDistCd,
            empChargerDpt = jobPosting.empChargerDpt,
            contactTelno = jobPosting.contactTelno,
            chargerFaxNo = jobPosting.chargerFaxNo,
            facilityType = jobPosting.facilityType,
            isBookmarked = isBookmarked,
            postedAt = jobPosting.postedAt,
            postedAtEstimated = jobPosting.postedAtEstimated,
            applicationStartOn = jobPosting.applicationStartOn,
            expiresAt = jobPosting.expiresAt,
            createdAt = jobPosting.createdAt,
            updatedAt = jobPosting.updatedAt,
            distanceKm = distanceKm,
            checkedAt = checkedAt,
            selectionSchedule = selectionSchedule,
        )
    }
}
