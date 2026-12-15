package duit.server.domain.job.service

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Province 단위 테스트")
class ProvinceTest {

    @Test
    fun `우편번호와 행정구역 표기가 달라도 같은 시도로 읽는다`() {
        assertThat(Province.of("(06236) 서울특별시 강남구 테헤란로 1")).isEqualTo("서울")
        assertThat(Province.of("06236 서울특별시 강남구")).isEqualTo("서울")
        assertThat(Province.of("서울 송파구")).isEqualTo("서울")
        assertThat(Province.of("강원특별자치도 원주시")).isEqualTo(Province.of("강원도 원주시"))
        assertThat(Province.of("전북특별자치도 전주시")).isEqualTo(Province.of("전라북도 전주시"))
        assertThat(Province.of("경기도 광주시 경충대로 1")).isEqualTo("경기")
    }

    @Test
    fun `통합한 광주와 전남은 한 지역이다`() {
        assertThat(Province.of("전남광주통합특별시 광주서구 상무대로 1"))
            .isEqualTo(Province.of("광주광역시 서구 상무대로 1"))
            .isEqualTo(Province.of("전라남도 순천시"))
    }

    @Test
    fun `여러 지역을 나열했거나 알 수 없는 주소는 null 이다`() {
        assertThat(Province.of("서울, 인천")).isNull()
        assertThat(Province.of("해외")).isNull()
        assertThat(Province.of(null)).isNull()
        assertThat(Province.of(" ")).isNull()
    }
}
