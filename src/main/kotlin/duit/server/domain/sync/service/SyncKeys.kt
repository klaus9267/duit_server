package duit.server.domain.sync.service

import java.time.LocalDate
import java.time.format.DateTimeParseException

/** 종류 안에서 한 줄을 가리키는 키. 한 사람이 만들 수 있는 줄 수가 여기서 정해지므로 아무 글이나 받지 않는다 */
object SyncKeys {

    /** 한 사람에 하나뿐인 것의 키 */
    const val ONLY = "main"

    private val DATES = LocalDate.of(2000, 1, 1)..LocalDate.of(2099, 12, 31)

    fun isOnly(key: String): Boolean = key == ONLY

    /** 2026-12-26 */
    fun isDate(key: String): Boolean = try {
        LocalDate.parse(key) in DATES
    } catch (_: DateTimeParseException) {
        false
    }

    /** 2026-12 */
    fun isMonth(key: String): Boolean = isDate("$key-01")
}
