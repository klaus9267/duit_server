package duit.server.domain.assistant.service

import duit.server.domain.assistant.dto.AssistantScreen
import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.dto.AssistantSuggestion
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.duty.service.DutySpaceRole

/** 앱이 칩으로 보여 주는 물을 만한 말. 누르면 text 가 그대로 질문이 된다 */
object AssistantSuggestions {
    private const val MAX_ITEMS = 6

    val NIGHTS = AssistantSuggestion("나이트 횟수", "이번 달 나이트 며칠이야?")
    val LONG_OFF = AssistantSuggestion("다음 긴 오프", "다음 긴 오프는 언제야?")
    val TOMORROW = AssistantSuggestion("내일 근무", "내일 근무 뭐야?")
    val IV_CALCULATOR = AssistantSuggestion("수액 계산기", "수액 주입 속도 계산기 만들어줘")

    private val EVENTS = AssistantSuggestion("행사 찾기", "이번 달 간호 행사 알려줘")
    private val QUIZ = AssistantSuggestion("O/X 퀴즈", "간호 O/X 퀴즈 3문제 내줘")

    private val FOR_NURSE = listOf(NIGHTS, IV_CALCULATOR, EVENTS, QUIZ)
    private val FOR_STUDENT = listOf(
        AssistantSuggestion("신규 간호사 공고", "신규 간호사 공고 마감 순으로 찾아줘"),
        EVENTS,
        IV_CALCULATOR,
        AssistantSuggestion("국시 퀴즈", "국시 대비 O/X 퀴즈 3문제 내줘"),
    )
    private val FOR_WAITING = listOf(
        AssistantSuggestion("발령 전 교육", "발령 전에 들을 교육 찾아줘"),
        EVENTS,
        IV_CALCULATOR,
        QUIZ,
    )
    private val FOR_ANYONE = listOf(
        AssistantSuggestion("신규 간호사 공고", "서울 신규 간호사 채용 공고 마감 순으로 보여줘"),
        AssistantSuggestion("이번 달 행사", "이번 달 간호 학술대회랑 세미나 알려줘"),
        IV_CALCULATOR,
        AssistantSuggestion("국시 퀴즈", "간호 국가고시 대비 O/X 퀴즈 10문제 내줘"),
    )
    private val FROM_MEMORIES = AssistantSuggestion("내 조건 공고", "내 조건에 맞는 새 공고 있는지 찾아줘")

    /** 입력창 위에 보일 것. [role] 은 근무 공간에서 고른 것으로, 고르지 않은 앱이면 null 이다 */
    fun of(screen: AssistantScreenContext?, hasMemories: Boolean, role: DutySpaceRole?): List<AssistantSuggestion> {
        val general = when (role) {
            DutySpaceRole.NURSE -> FOR_NURSE
            DutySpaceRole.STUDENT -> FOR_STUDENT
            DutySpaceRole.WAITING -> FOR_WAITING
            null -> if (hasMemories) listOf(FROM_MEMORIES) + FOR_ANYONE else FOR_ANYONE
        }
        return (aboutScreen(screen) + general).distinctBy { it.text }.take(MAX_ITEMS)
    }

    private fun aboutScreen(screen: AssistantScreenContext?): List<AssistantSuggestion> = when {
        screen?.ref?.kind == EntityKind.JOB -> listOf(
            AssistantSuggestion("핵심만 정리", "이 공고 핵심 조건만 정리해줘"),
            AssistantSuggestion("비슷한 공고", "이 공고랑 비슷한 조건의 다른 공고도 찾아줘"),
            AssistantSuggestion("병원 정보", "이 병원 정보랑 지금 모집 중인 공고 보여줘"),
            AssistantSuggestion("지원 준비", "이 공고 지원할 때 자기소개서랑 면접 준비 도와줘"),
        )
        screen?.ref?.kind == EntityKind.EVENT -> listOf(
            AssistantSuggestion("행사 요약", "이 행사 핵심만 정리해줘"),
            AssistantSuggestion("비슷한 행사", "이 행사랑 비슷한 다른 행사도 찾아줘"),
            AssistantSuggestion("북마크", "이 행사 북마크해줘"),
        )
        screen?.ref?.kind == EntityKind.COMPANY -> listOf(
            AssistantSuggestion("병원 한눈에", "이 병원 정보 한눈에 보여줘"),
            AssistantSuggestion("새 공고 알림", "이 병원 새 채용 공고 올라오면 알려줘"),
        )
        screen?.ref?.kind == EntityKind.VOLUNTEER -> listOf(
            AssistantSuggestion("신청 방법", "이 봉사 신청 방법이랑 자격 알려줘"),
            AssistantSuggestion("비슷한 봉사", "이 봉사랑 비슷한 다른 봉사도 찾아줘"),
        )
        screen?.screen == AssistantScreen.BOOKMARKS || screen?.screen == AssistantScreen.CALENDAR -> listOf(
            AssistantSuggestion("마감 임박 정리", "북마크한 공고랑 행사 마감 임박한 순으로 정리해줘"),
            AssistantSuggestion("지난 항목 정리", "북마크 중에 이미 끝난 행사 정리해줘"),
        )
        else -> emptyList()
    }
}
