package duit.server.domain.duty.service

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("DefaultDutyTypes — 앱과 약속한 기본 근무 종류")
class DefaultDutyTypesTest {

    @Test
    fun `번호는 배포한 앱이 쓰는 그대로이고, 값은 앱이 보내도 받아 주는 값이다`() {
        val typeIds = listOf("D", "E", "N", "T", "O", "em", "V", "hf", "sl", "sk")

        assertThat(typeIds).allSatisfy { assertThatCode { DefaultDutyTypes[it]!!.requireValid() }.doesNotThrowAnyException() }
        assertThat(DefaultDutyTypes["d"]).isNull()
    }
}
