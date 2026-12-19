package duit.server.domain.job.entity

enum class AddressLocationStatus {
    /** 아직 좌표를 찾지 않음 */
    PENDING,

    /** 좌표를 찾음 */
    RESOLVED,

    /** 주소 DB 에 없는 주소. 주소 DB 가 갱신될 수 있어 드물게 다시 찾는다 */
    NOT_FOUND,

    /** 네트워크·호출 제한 같은 일시 오류. 간격을 늘려 가며 다시 찾는다 */
    FAILED,
}
