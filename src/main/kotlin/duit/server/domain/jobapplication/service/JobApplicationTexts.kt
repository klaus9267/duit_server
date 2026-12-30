package duit.server.domain.jobapplication.service

import duit.server.domain.common.extensions.ellipsize
import duit.server.domain.deadline.service.DeadlineAlarmTexts
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.SelectionChange

/** 지원한 곳의 날짜가 새로 나오거나 바뀌었다는 알림의 글. 알림함에 남기는 글과 푸시가 같다 */
internal object JobApplicationTexts {

    fun title(posting: JobPosting, changes: List<SelectionChange>): String {
        val news = when {
            changes.all(SelectionChange::kept) -> "공고에 다른 날짜가 나왔어요"
            changes.all { it.mine == null } -> "전형 일정이 나왔어요"
            else -> "전형 일정이 바뀌었어요"
        }
        val name = listOf(posting.company?.corpNm, posting.wantedTitle).firstOrNull { !it.isNullOrBlank() } ?: "지원한 곳"
        return "${name.ellipsize(DeadlineAlarmTexts.TITLE_LENGTH - news.length - 1)} $news"
    }

    fun body(changes: List<SelectionChange>): String = changes.joinToString(" · ") { change ->
        val posted = DeadlineAlarmTexts.dayText(change.posted)
        val mine = change.mine?.let(DeadlineAlarmTexts::dayText)
        when {
            mine == null -> "${change.step.label} $posted"
            change.kept -> "공고에는 ${change.step.label} $posted, 직접 넣은 날짜는 $mine"
            else -> "${change.step.label} $mine → $posted"
        }
    }
}
