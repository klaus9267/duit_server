package duit.server.domain.job.repository

import com.querydsl.core.types.dsl.BooleanExpression
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.QJobPosting
import duit.server.domain.job.entity.SourceType
import java.time.LocalDate

/**
 * 앱 목록에 공고를 보여 주는 조건. 채용 목록·달력과 회사의 "진행 중 공고 수" 가 같은 기준을 쓴다.
 * 회사 화면의 공고 수와, 그 회사로 거른 채용 목록의 공고 수가 어긋나지 않게 하기 위해서다.
 */
internal object JobPostingListing {

    /** 목록·달력 공통 노출 조건 */
    fun conditions(jobPosting: QJobPosting, bookmarkedOnly: Boolean = false): List<BooleanExpression> = listOfNotNull(
        jobPosting.isActive.isTrue,
        nurseTarget(jobPosting),
        // 우선 출처와 겹치는 공고(잡알리오·병원 채용 페이지)는 숨긴다. 사용자가 직접 북마크한 공고 목록에서는 그대로 보여 준다
        jobPosting.duplicateOfId.isNull.takeUnless { bookmarkedOnly },
    )

    /** 간호사 공고. 직종코드는 고용24 코드이고, 다른 출처는 수집할 때 간호사 공고만 골라 저장한다 */
    fun nurseTarget(jobPosting: QJobPosting): BooleanExpression =
        jobPosting.jobsCd.`in`(JobPosting.NURSE_TARGET_JOB_CODES).or(jobPosting.sourceType.ne(SourceType.WORK24))

    /** 목록은 마감이 지난 공고를 빼고 보여 준다 (달력은 지난 날짜도 그리므로 쓰지 않는다) */
    fun notExpired(jobPosting: QJobPosting, today: LocalDate = LocalDate.now()): BooleanExpression =
        jobPosting.expiresAt.isNull.or(jobPosting.expiresAt.goe(today.atStartOfDay()))

    /** 지금 목록에 보이는 공고 */
    fun open(jobPosting: QJobPosting): BooleanExpression =
        (conditions(jobPosting) + notExpired(jobPosting)).reduce(BooleanExpression::and)
}
