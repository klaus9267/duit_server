package duit.server.domain.duty.service

import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.service.SyncDocumentType
import duit.server.domain.sync.service.SyncKeys
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.LocalDate

/** 근무 공간에서 다른 기기에 전하기만 하는 값 */
@Configuration
class DutyDocuments {

    @Bean
    fun dutySpaceSettings() = SyncDocumentType(SETTINGS, DutySpaceSettings::class.java, SyncKeys::isOnly)

    @Bean
    fun dutyMonths() = SyncDocumentType("dutyMonths", DutyMonth::class.java, SyncKeys::isMonth)

    companion object {
        const val SETTINGS = "dutySpaceSettings"
    }
}

/** 근무 공간의 첫 화면. 한 기기에서 고르면 다른 기기는 묻지 않는다 */
data class DutySpaceSettings(
    /** 어떤 사람인지. 아직 고르지 않았으면 null */
    val role: DutySpaceRole? = null,

    /** 앱을 열면 근무 공간부터 보여 준다 */
    val opensFirst: Boolean = false,
) : SyncValue {
    override fun requireValid() = Unit
}

enum class DutySpaceRole {
    NURSE,
    STUDENT,

    /** 합격하고 입사를 기다리는 사람 */
    WAITING,
}

/** 달마다 하나씩 적는 것 */
data class DutyMonth(
    /** 희망 오프 신청 마감일 */
    val wishDeadline: LocalDate? = null,
) : SyncValue {
    override fun requireValid() = Unit
}
