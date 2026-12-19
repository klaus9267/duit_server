package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.dto.VolunteerCursor
import duit.server.domain.volunteer.dto.VolunteerFeedCondition
import duit.server.domain.volunteer.dto.VolunteerOrigin
import duit.server.domain.volunteer.dto.VolunteerSort
import duit.server.domain.volunteer.entity.VolunteerProgram

interface VolunteerProgramRepositoryCustom {

    /** 마감순·최신순 한 쪽 ([limit] 개). 기관을 함께 읽는다 (행사는 읽지 않는다: eventId, thumbnail 이 카드에 있다) */
    fun findFeed(condition: VolunteerFeedCondition, sort: VolunteerSort, cursor: VolunteerCursor?, limit: Int): List<VolunteerProgram>

    /** 거리순 후보: 조건에 맞고 [origin] 반경 안 사각형에 드는 카드의 좌표 */
    fun findLocated(condition: VolunteerFeedCondition, origin: VolunteerOrigin): List<LocatedProgram>

    /** 기관의 카드 (모집 중 먼저, 그다음 최근 마감) */
    fun findByOrganization(organizationId: Long, limit: Int): List<VolunteerProgram>
}

data class LocatedProgram(val id: Long, val latitude: Double, val longitude: Double)
