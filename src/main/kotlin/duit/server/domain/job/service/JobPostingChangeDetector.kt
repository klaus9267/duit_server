package duit.server.domain.job.service

import duit.server.domain.job.dto.JobDeadline
import duit.server.domain.job.dto.JobDeadlineChange
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.reading.JobTraitReader
import duit.server.domain.subscription.service.matcher.KeywordMatcher
import java.time.LocalDate

/**
 * 새로 읽은 공고의 마감이나 지원 자격이 저장해 둔 것과 다른지. 북마크한 사람에게 바로 알리므로 확실히 바뀐 것만 고른다.
 *
 * - 마감: 정해진 날이 다른 날로, 또는 채용시까지와 정해진 날 사이에서 바뀐 것. 마감을 모르던 공고에 날짜가 생기거나 없어진 것은
 *   공고가 아니라 읽은 결과가 달라진 것일 수 있어 넣지 않는다. 이미 지난 날로 바뀐 것도 알릴 때가 아니다.
 * - 지원 자격: 받는 경력, 학력, 자격면허. 한쪽이 비어 있으면 출처가 잠시 주지 않은 것일 수 있어 견주지 않는다.
 *   글은 공백·문장부호·대소문자를 빼고 견준다 ([KeywordMatcher.normalize]).
 */
object JobPostingChangeDetector {

    fun detect(before: JobPosting, detail: JobPostingWork24Detail, today: LocalDate): JobPostingChange? {
        val after = JobPosting(wantedAuthNo = before.wantedAuthNo, sourceType = before.sourceType).apply { updateWork24Detail(detail) }
        val deadline = deadlineChange(deadlineOf(before), deadlineOf(after), today)
        val requirementsChanged = educationChanged(before, after) || certificateChanged(before, after) || careersChanged(before, after, today)
        if (deadline == null && !requirementsChanged) return null
        return JobPostingChange(before.id!!, deadline, requirementsChanged)
    }

    private fun deadlineOf(posting: JobPosting): JobDeadline? = CloseType.of(posting.expiresAt, posting.receiptCloseDt)
        ?.let { JobDeadline(it, posting.expiresAt?.toLocalDate()) }

    private fun deadlineChange(before: JobDeadline?, after: JobDeadline?, today: LocalDate): JobDeadlineChange? {
        if (before == null || after == null || before == after) return null
        if (before.closeType == CloseType.ONGOING || after.closeType == CloseType.ONGOING) return null
        if (after.date?.isBefore(today) == true) return null
        return JobDeadlineChange(before, after)
    }

    /** 학력은 "대졸(2~3년), 대졸(4년)" 처럼 여럿이 올 수 있어 나눠서 순서 없이 견준다 */
    private fun educationChanged(before: JobPosting, after: JobPosting): Boolean =
        differs(before.eduNm.orEmpty().split(','), after.eduNm.orEmpty().split(','))

    /** 병원 채용 페이지의 자격 요건은 공고를 읽고 간추린 글이라, 공고가 그대로여도 말이 달라진다. 받는 경력으로만 견준다 */
    private fun certificateChanged(before: JobPosting, after: JobPosting): Boolean =
        before.sourceType != SourceType.HOSPITAL &&
            differs(listOf(before.certificate.orEmpty()), listOf(after.certificate.orEmpty()))

    private fun differs(before: List<String>, after: List<String>): Boolean {
        val previous = before.map(KeywordMatcher::normalize).filter(String::isNotEmpty).toSet()
        val current = after.map(KeywordMatcher::normalize).filter(String::isNotEmpty).toSet()
        return previous.isNotEmpty() && current.isNotEmpty() && previous != current
    }

    /**
     * 저장해 둔 경력 대신 앞뒤 글을 지금 규칙으로 함께 읽는다. 규칙을 고쳐 배포한 것이 공고가 바뀐 것으로 보이지 않는다.
     * 글이 그대로인 공고는 읽지 않는다 (정규식이라 공고가 많으면 오래 걸린다)
     */
    private fun careersChanged(before: JobPosting, after: JobPosting, today: LocalDate): Boolean {
        if (JobTraitReader.CAREER_TEXTS.all { it.get(before) == it.get(after) }) return false
        val previous = careerBitsOf(before, comparedWith = after, today)
        val current = careerBitsOf(after, comparedWith = before, today)
        // 0 은 받는 경력을 읽어 내지 못한 것이다
        return previous != 0 && current != 0 && previous != current
    }

    private fun careerBitsOf(posting: JobPosting, comparedWith: JobPosting, today: LocalDate): Int {
        val common = JobPosting(wantedAuthNo = posting.wantedAuthNo, sourceType = posting.sourceType)
        JobTraitReader.CAREER_TEXTS
            .filterNot { it.get(comparedWith).isNullOrBlank() }
            .forEach { it.set(common, it.get(posting)) }
        return JobTraitReader.read(common, today).careerBits
    }
}
