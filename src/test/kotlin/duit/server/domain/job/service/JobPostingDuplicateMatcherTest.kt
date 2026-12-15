package duit.server.domain.job.service

import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("JobPostingDuplicateMatcher 단위 테스트")
class JobPostingDuplicateMatcherTest {

    private val posted = LocalDateTime.of(2026, 11, 2, 0, 0)
    private val deadline = LocalDateTime.of(2026, 11, 17, 0, 0)

    // 2026-11-15 운영 데이터에서 실제로 겹친 한 쌍
    private val alio = JobPostingDuplicateCandidate(
        id = 1L,
        title = "대한적십자사 인천사할린동포복지회관 계약직원(간호사) 채용 공고_육아휴직 대체",
        companyName = "대한적십자사",
        postedAt = posted,
        expiresAt = deadline,
    )
    private val work24 = JobPostingDuplicateCandidate(
        id = 10L,
        title = "대한적십자사 인천사할린동포복지회관 비정규직(간호사) 직원채용을 아래와 같이 공고합니다.",
        companyName = "인천사할린동포복지회관",
        postedAt = posted,
        expiresAt = deadline,
    )

    @Test
    fun `기관명이 서로 다르게 적혀도 지점명이 제목에 있고 마감일과 제목이 같으면 같은 공고다`() {
        assertThat(JobPostingDuplicateMatcher.findOriginal(alio, listOf(work24))).isEqualTo(work24)
    }

    @Test
    fun `같은 기관의 다른 지점 공고는 마감일이 같아도 제목이 달라 같은 공고가 아니다`() {
        val otherBranch = alio.copy(title = "[울산혈액원] 비정규직 초단시간 간호사 모집 공고")

        assertThat(JobPostingDuplicateMatcher.findOriginal(otherBranch, listOf(work24))).isNull()
    }

    @Test
    fun `마감일이 다르면 제목이 같아도 같은 공고가 아니다`() {
        val later = work24.copy(expiresAt = deadline.plusDays(1))

        assertThat(JobPostingDuplicateMatcher.findOriginal(alio, listOf(later))).isNull()
    }

    @Test
    fun `기관이 다르면 마감일과 제목이 같아도 같은 공고가 아니다`() {
        val sameTitleOtherOrganization = work24.copy(companyName = "서울요양원", title = alio.title!!.replace("대한적십자사 인천사할린동포복지회관 ", ""))
        val alioWithoutBranchInTitle = alio.copy(title = sameTitleOtherOrganization.title)

        assertThat(JobPostingDuplicateMatcher.findOriginal(alioWithoutBranchInTitle, listOf(sameTitleOtherOrganization))).isNull()
    }

    @Test
    fun `마감일 없는 고용24 공고는 등록일이 3일 이내일 때만 같은 공고로 본다`() {
        val openEndedNear = work24.copy(expiresAt = null, postedAt = posted.plusDays(3))
        val openEndedFar = work24.copy(expiresAt = null, postedAt = posted.plusDays(4))

        assertThat(JobPostingDuplicateMatcher.findOriginal(alio, listOf(openEndedNear))).isEqualTo(openEndedNear)
        assertThat(JobPostingDuplicateMatcher.findOriginal(alio, listOf(openEndedFar))).isNull()
    }

    @Test
    fun `여럿이 겹치면 제목이 가장 비슷한 공고, 같으면 id 가 작은 공고를 고른다`() {
        val lessSimilar = work24.copy(id = 5L, title = "인천사할린동포복지회관 간호사 채용")
        val sameAsWork24 = work24.copy(id = 20L)

        assertThat(JobPostingDuplicateMatcher.findOriginal(alio, listOf(sameAsWork24, lessSimilar, work24)))
            .isEqualTo(work24)
    }

    @Test
    fun `알려 준 공고는 기관명과 제목이 달라도 마감일이 7일 이내면 같은 공고다`() {
        val hospital = JobPostingDuplicateCandidate(
            id = 30L,
            title = "2027년도 신규 간호사 공개채용",
            companyName = "서울아산병원",
            postedAt = posted,
            expiresAt = deadline.plusDays(7),
        )
        val renamed = work24.copy(companyName = "재단법인 아산사회복지재단", title = "간호직 신규 채용")

        assertThat(JobPostingDuplicateMatcher.findHinted(hospital, listOf(renamed))).isEqualTo(renamed)
        assertThat(JobPostingDuplicateMatcher.findHinted(hospital.copy(expiresAt = deadline.plusDays(8)), listOf(renamed))).isNull()
    }

    @Test
    fun `알려 준 공고는 한쪽에 마감일이 없으면 등록일이 30일 이내일 때만 같은 공고다`() {
        val untilFilled = alio.copy(id = 30L, expiresAt = null)

        assertThat(JobPostingDuplicateMatcher.findHinted(untilFilled, listOf(work24.copy(postedAt = posted.plusDays(30)))))
            .isNotNull()
        assertThat(JobPostingDuplicateMatcher.findHinted(untilFilled, listOf(work24.copy(postedAt = posted.minusDays(31)))))
            .isNull()
    }

    @Test
    fun `이름이 같아도 근무지 시도가 다르면 같은 공고가 아니다`() {
        val jeju = JobPostingDuplicateCandidate(30L, "간호사 채용", "중앙병원", posted, deadline, workRegion = "제주특별자치도 제주시 연북로 1")
        val seoul = jeju.copy(id = 10L, workRegion = "(04533) 서울특별시 중구 을지로 1")

        assertThat(JobPostingDuplicateMatcher.findOriginal(jeju, listOf(seoul))).isNull()
        assertThat(JobPostingDuplicateMatcher.findHinted(jeju, listOf(seoul))).isNull()
        assertThat(JobPostingDuplicateMatcher.findOriginal(jeju, listOf(seoul.copy(workRegion = "제주 제주시")))).isNotNull()
        assertThat(JobPostingDuplicateMatcher.findOriginal(jeju, listOf(seoul.copy(workRegion = null)))).isNotNull()
    }

    @Test
    fun `알려 준 공고가 여럿이면 제목이 가장 비슷한 공고, 같으면 id 가 작은 공고를 고른다`() {
        val hospital = alio.copy(id = 30L)
        val lessSimilar = work24.copy(id = 5L, title = "간호사 채용")
        val sameAsWork24 = work24.copy(id = 20L)

        assertThat(JobPostingDuplicateMatcher.findHinted(hospital, listOf(sameAsWork24, lessSimilar, work24))).isEqualTo(work24)
        assertThat(JobPostingDuplicateMatcher.findHinted(hospital, emptyList())).isNull()
    }
}
