package duit.server.domain.ward.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("WardNames - 근무표에 적힌 이름")
class WardNamesTest {

    private val wardNames = WardNames("test-key")

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource("강예린, 강○린", "남궁민수, 남○민수", "김솔, 김○", "' 강 예린 ', 강○린", "강예린A, 강○린A", "김, 김○", "알렉산드라, 알○드라")
    fun `두 번째 글자를 가리고, 긴 이름은 앞 한 자와 뒤 두 자만 남긴다`(name: String, masked: String) {
        assertThat(WardNames.mask(name)).isEqualTo(masked)
    }

    @Test
    fun `적은 모양만 다른 이름은 같은 사람이고, 병동이나 키가 다르면 이어 볼 수 없다`() {
        val hash = wardNames.hash(1, "강예린A")

        assertThat(hash).hasSize(64)
        assertThat(wardNames.hash(1, " 강 예린a")).isEqualTo(hash)
        assertThat(wardNames.hash(1, "\u1100\u1161\u11BC\u110B\u1168\u1105\u1175\u11ABA")).describedAs("자모로 나눈 글자").isEqualTo(hash)
        assertThat(listOf(wardNames.hash(2, "강예린A"), wardNames.hash(1, "강예린B"), WardNames("other").hash(1, "강예린A"))).doesNotContain(hash)
    }

    @Test
    fun `키가 없으면 준비되지 않았다고 답한다`() {
        val withoutKey = WardNames(" ")

        assertThat(withoutKey.available).isFalse()
        assertThatThrownBy { withoutKey.hash(1, "강예린") }
            .isInstanceOfSatisfying(ApiException::class.java) { assertThat(it.errorCode).isEqualTo(ErrorCode.FEATURE_NOT_READY) }
    }
}
