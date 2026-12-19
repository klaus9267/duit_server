package duit.server.support.fixture

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.entity.BannedIp
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.bookmark.entity.Bookmark
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.entity.EventType
import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EducationLevel
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.JobBookmark
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.CompanyBookmark
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SalaryType
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.ProviderType
import duit.server.domain.user.entity.User
import duit.server.domain.view.entity.View
import org.springframework.mock.web.MockMultipartFile
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object TestFixtures {

    fun host(
        name: String = "테스트 주최자",
        thumbnail: String? = null,
    ): Host = Host(
        name = name,
        thumbnail = thumbnail,
    )

    fun user(
        email: String? = "test@example.com",
        nickname: String = "테스트유저",
        providerType: ProviderType? = ProviderType.GOOGLE,
        providerId: String? = "test-provider-id",
        alarmSettings: AlarmSettings? = AlarmSettings(),
        deviceToken: String? = null,
        deviceTokens: List<String> = emptyList(),
    ): User {
        val user = User(
            email = email,
            nickname = nickname,
            providerType = providerType,
            providerId = providerId,
            alarmSettings = alarmSettings,
        )
        (listOfNotNull(deviceToken) + deviceTokens).distinct().forEach(user::registerDeviceToken)
        return user
    }

    fun event(
        title: String = "테스트 행사",
        startAt: LocalDateTime? = LocalDateTime.now().plusDays(7),
        endAt: LocalDateTime? = LocalDateTime.now().plusDays(8),
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime? = null,
        uri: String = "https://example.com/event",
        thumbnail: String? = null,
        status: EventStatus = EventStatus.PENDING,
        statusGroup: EventStatusGroup = EventStatusGroup.PENDING,
        eventType: EventType = EventType.CONFERENCE,
        host: Host? = null,
        hosts: List<Host> = listOfNotNull(host),
    ): Event = Event(
        title = title,
        startAt = startAt,
        endAt = endAt,
        recruitmentStartAt = recruitmentStartAt,
        recruitmentEndAt = recruitmentEndAt,
        uri = uri,
        thumbnail = thumbnail,
        status = status,
        statusGroup = statusGroup,
        eventType = eventType,
        hosts = hosts,
    )

    fun bookmark(
        user: User,
        event: Event,
        isAddedToCalendar: Boolean = false,
    ): Bookmark = Bookmark(
        user = user,
        event = event,
        isAddedToCalendar = isAddedToCalendar,
    )

    fun view(
        event: Event,
        count: Int = 0,
    ): View = View(
        event = event,
        count = count,
    )

    fun alarm(
        user: User,
        event: Event,
        type: AlarmType = AlarmType.EVENT_START,
        isRead: Boolean = false,
        subscriptionLabel: String? = null,
    ): Alarm = Alarm(
        user = user,
        event = event,
        type = type,
        isRead = isRead,
        subscriptionLabel = subscriptionLabel,
    )

    // 업로드는 파일 앞부분의 서명으로 이미지 형식을 확인한다. PNG 서명과 IHDR 길이만 있는 최소 파일
    val PNG_BYTES: ByteArray = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D)

    fun pngFile(name: String, originalFilename: String = "logo.png") =
        MockMultipartFile(name, originalFilename, "image/png", PNG_BYTES)

    fun admin(
        user: User,
        adminId: String = "testadmin",
        password: String = "encoded-password",
    ): Admin = Admin(
        user = user,
        adminId = adminId,
        password = password,
    )

    fun bannedIp(
        ipAddress: String = "192.168.1.100",
        failureCount: Int = 0,
        isBanned: Boolean = false,
    ): BannedIp = BannedIp(
        ipAddress = ipAddress,
        failureCount = failureCount,
        isBanned = isBanned,
    )

    fun jobPosting(
        wantedAuthNo: String = "test-${System.nanoTime()}",
        title: String = "테스트 간호사 채용",
        companyName: String = "테스트 병원",
        jobCategory: String? = "간호사",
        jobsCd: String? = "304000",
        location: String? = "서울특별시 강남구",
        workRegion: WorkRegion? = WorkRegion.SEOUL,
        workDistrict: String? = "강남구",
        employmentType: EmploymentType? = EmploymentType.FULL_TIME,
        careerMin: Int? = null,
        careerMax: Int? = null,
        educationLevel: EducationLevel? = EducationLevel.ASSOCIATE,
        salaryMin: Long? = 35_000_000,
        salaryMax: Long? = 45_000_000,
        salaryType: SalaryType? = SalaryType.ANNUAL,
        postingUrl: String = "https://example.com/job",
        postedAt: LocalDateTime? = LocalDateTime.now().minusDays(1),
        expiresAt: LocalDateTime? = LocalDateTime.now().plusDays(30),
        closeType: CloseType = CloseType.FIXED,
        isActive: Boolean = true,
        workHoursPerWeek: Int? = 40,
    ): JobPosting = JobPosting(
        wantedAuthNo = wantedAuthNo,
        isActive = isActive,
    ).apply {
        updateWork24Detail(
            detail = JobPostingWork24Detail(
                jobsNm = jobCategory,
                wantedTitle = title,
                receiptCloseDt = when (closeType) {
                    CloseType.ON_HIRE -> "채용시까지"
                    CloseType.ONGOING -> "상시"
                    CloseType.FIXED -> expiresAt?.toString()
                },
                expiresAt = expiresAt,
                postedAt = postedAt,
                empTpNm = employmentType?.displayName,
                salTpNm = salaryType?.displayName,
                salaryMin = salaryMin,
                enterTpNm = when {
                    careerMin == null && careerMax == null -> null
                    careerMin == 0 && careerMax == null -> "신입"
                    careerMin != null && careerMax == null -> "경력 ${careerMin}년 이상"
                    careerMin != null && careerMax != null -> "경력 ${careerMin}~${careerMax}년"
                    else -> "경력무관"
                },
                eduNm = educationLevel?.displayName,
                workRegion = workRegion?.displayName ?: location,
                dtlRecrContUrl = postingUrl,
                jobsCd = jobsCd,
                empTpCd = employmentType?.name,
                salTpCd = salaryType?.name,
                workdayWorkhrCont = workHoursPerWeek?.let { "주 ${it}시간" },
            ),
            company = Company(corpNm = companyName)
        )
    }

    /** 잡알리오 수집기가 만드는 모양 그대로의 공고. 코드 목록은 쉼표 구분 잡알리오 코드 */
    fun alioJobPosting(
        serialNumber: Long = System.nanoTime(),
        title: String = "국립중앙의료원 신규간호사 채용 공고",
        institutionName: String = "국립중앙의료원",
        regionCodes: String = "R3010",
        regionNames: String = "서울",
        hireTypeCodes: String = "R1010",
        hireTypeNames: String = "정규직",
        postedAt: LocalDateTime = LocalDateTime.now().minusDays(1).truncatedTo(ChronoUnit.DAYS),
        expiresAt: LocalDateTime = LocalDateTime.now().plusDays(10).truncatedTo(ChronoUnit.DAYS),
        isActive: Boolean = true,
        duplicateOfId: Long? = null,
    ): JobPosting = JobPosting(
        wantedAuthNo = "ALIO-$serialNumber",
        sourceType = SourceType.ALIO,
        isActive = isActive,
        duplicateOfId = duplicateOfId,
    ).apply {
        updateWork24Detail(
            detail = JobPostingWork24Detail(
                jobsNm = "간호사",
                wantedTitle = title,
                receiptCloseDt = expiresAt.format(DateTimeFormatter.BASIC_ISO_DATE),
                expiresAt = expiresAt,
                postedAt = postedAt,
                empTpNm = hireTypeNames,
                workRegion = regionNames,
                dtlRecrContUrl = "https://job.alio.go.kr/recruitview.do?idx=$serialNumber",
                regionCd = regionCodes,
                empTpCd = hireTypeCodes,
            ),
            company = Company(corpNm = institutionName),
        )
    }

    fun hospitalJobPosting(
        title: String = "2026년 신규간호사 채용",
        hospitalName: String = "듀잇대학교병원",
        address: String = "서울특별시 종로구 대학로 101",
        regionCode: String? = "11",
        employmentTypes: String = "정규직",
        postedAt: LocalDateTime = LocalDateTime.now().minusDays(1).truncatedTo(ChronoUnit.DAYS),
        expiresAt: LocalDateTime? = LocalDateTime.now().plusDays(10).truncatedTo(ChronoUnit.DAYS),
        isActive: Boolean = true,
        duplicateOfId: Long? = null,
    ): JobPosting = JobPosting(
        wantedAuthNo = "HOSP-%024x".format(System.nanoTime()),
        sourceType = SourceType.HOSPITAL,
        isActive = isActive,
        duplicateOfId = duplicateOfId,
    ).apply {
        updateWork24Detail(
            detail = JobPostingWork24Detail(
                jobsNm = "간호사",
                wantedTitle = title,
                receiptCloseDt = expiresAt?.format(DateTimeFormatter.BASIC_ISO_DATE) ?: "채용시까지",
                expiresAt = expiresAt,
                postedAt = postedAt,
                empTpNm = employmentTypes,
                workRegion = address,
                dtlRecrContUrl = "https://recruit.example.ac.kr/notice/${System.nanoTime()}",
                regionCd = regionCode,
            ),
            company = Company(corpNm = hospitalName, corpAddr = address),
        )
    }

    fun jobBookmark(
        user: User,
        jobPosting: JobPosting,
    ): JobBookmark = JobBookmark(
        user = user,
        jobPosting = jobPosting,
    )

    fun company(
        corpNm: String? = "테스트 회사",
        businessNumber: String? = "test-${System.nanoTime()}",
        reperNm: String? = "홍길동",
    ): Company = Company(
        corpNm = corpNm,
        businessNumber = businessNumber,
        reperNm = reperNm,
    )

    fun companyBookmark(
        user: User,
        company: Company,
    ): CompanyBookmark = CompanyBookmark(
        user = user,
        company = company,
    )
}
