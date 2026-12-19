package duit.server.support.fixture

import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.eventtype.service.EventTypeInfo
import duit.server.domain.eventtype.service.EventTypeSnapshot
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk

/** 단위 테스트의 행사 유형. 이름·순서·대체 유형은 V18 의 기본 유형과 같다 (EventTypesMigrationTest 가 확인) */
object EventTypeFixtures {

    val BUILT_IN_NAMES: Map<String, String> = linkedMapOf(
        "CONFERENCE" to "컨퍼런스/학술대회",
        "SEMINAR" to "세미나",
        "WEBINAR" to "웨비나",
        "WORKSHOP" to "워크숍",
        "CONTEST" to "공모전",
        "CONTINUING_EDUCATION" to "보수교육",
        "EDUCATION" to "교육",
        "VOLUNTEER" to "봉사",
        "TRAINING" to "연수",
        "SUPPORTERS" to "서포터즈",
        "ETC" to "기타",
    )

    fun builtIns(): List<EventTypeInfo> = BUILT_IN_NAMES.entries.mapIndexed { index, (code, name) ->
        EventTypeInfo(code = code, name = name, description = "$name 설명", displayOrder = (index + 1) * 10, legacyCode = code)
    }

    /** 관리자가 추가한 유형 (옛 앱에는 연수로 보인다) */
    val INTERNSHIP = EventTypeInfo(code = "INTERNSHIP", name = "인턴십·수련", description = "인턴십 설명", displayOrder = 95, legacyCode = "TRAINING")

    fun snapshot(vararg extra: EventTypeInfo): EventTypeSnapshot = EventTypeSnapshot(builtIns() + extra)

    /** 늘 같은 목록을 주는 유형 목록 */
    fun catalog(snapshot: EventTypeSnapshot = snapshot()): EventTypeCatalog = mockk {
        every { snapshot() } returns snapshot
        every { snapshotContaining(any()) } returns snapshot
        every { invalidate() } just Runs
        every { invalidateAfterCommit() } just Runs
    }
}
