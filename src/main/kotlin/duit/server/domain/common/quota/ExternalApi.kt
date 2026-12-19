package duit.server.domain.common.quota

/**
 * 일일 호출 한도가 있는 외부 API (공공데이터포털은 오퍼레이션마다 한도가 따로다).
 * [dailyLimit] 은 공급자 한도, [budget] 은 그중 쓰는 몫이다 — 수동 재실행과 배포 직후 재수집에 남겨 둔다.
 */
enum class ExternalApi(val displayName: String, val dailyLimit: Int, budgetRatio: Double = 0.9) {
    V1365_LIST("1365 봉사 목록", 1_000),
    V1365_DETAIL("1365 봉사 상세", 1_000),
    VMS_LIST("VMS 모집 목록", 10_000),
    VMS_CENTERS("VMS 센터 목록", 10_000);

    val budget: Int = (dailyLimit * budgetRatio).toInt()
}
