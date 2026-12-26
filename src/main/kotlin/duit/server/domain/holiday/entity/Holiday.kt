package duit.server.domain.holiday.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDate

/** 달력에 빨간 날로 보이는 공휴일. 해마다 다음 해 것을 더하고, 임시공휴일은 정해지면 더한다 */
@Entity
@Table(name = "holidays")
class Holiday(
    @Id
    val holidayDate: LocalDate,

    @Column(nullable = false, length = NAME_LENGTH)
    val name: String,
) {
    companion object {
        const val NAME_LENGTH = 50
    }
}
