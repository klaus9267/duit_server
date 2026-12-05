package duit.server.domain.job.entity

/** 선언 순서가 동기화 순서이자 중복 공고 우선순위다. 앞에 있는 출처가 우선한다. */
enum class SourceType(val displayName: String) {
    WORK24("고용24"),
    ALIO("잡알리오"),
}
