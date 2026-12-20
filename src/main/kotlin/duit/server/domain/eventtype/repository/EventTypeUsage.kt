package duit.server.domain.eventtype.repository

/** 유형별 행사·구독 수 (GROUP BY 결과) */
interface EventTypeUsage {
    val code: String
    val count: Long
}
