package duit.server.domain.volunteer.service.classify

import duit.server.domain.job.entity.WorkRegion
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class VolunteerRegionsTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(
        "서울특별시 종로구 대학로 101, SEOUL",
        "[서울] 서울특별시 영등포구, SEOUL",
        "(03080) 서울 종로구 대학로, SEOUL",
        "경기도 성남시 분당구 구미로, GYEONGGI",
        "강원특별자치도 춘천시, GANGWON",
        "전북특별자치도 전주시 덕진구, JEONBUK",
        "전남광주 북구, GWANGJU",
        "전남광주 순천시, JEONNAM",
        "충청남도 천안시 동남구, CHUNGNAM",
    )
    fun `주소의 첫머리로 지역을 안다`(address: String, region: WorkRegion) {
        assertThat(VolunteerRegions.ofText(address)).isEqualTo(region)
    }

    @Test
    fun `모르는 주소는 null`() {
        assertThat(VolunteerRegions.ofText("온라인")).isNull()
        assertThat(VolunteerRegions.ofText(null)).isNull()
        assertThat(VolunteerRegions.ofText("전남광주")).isNull()
    }

    @Test
    fun `시군구는 시도 다음 첫 시·군·구 낱말`() {
        assertThat(VolunteerRegions.sigunguOf("서울특별시 종로구 대학로 101")).isEqualTo("종로구")
        assertThat(VolunteerRegions.sigunguOf("경기도 성남시 분당구")).isEqualTo("성남시")
        assertThat(VolunteerRegions.sigunguOf("세종특별자치시 한누리대로 2130")).isNull()
    }

    @Test
    fun `1365 시도 코드 — 특별자치도 전환 뒤 코드도 안다`() {
        assertThat(VolunteerRegions.ofSidoCode("6110000")).isEqualTo(WorkRegion.SEOUL)
        assertThat(VolunteerRegions.ofSidoCode("6530000")).isEqualTo(WorkRegion.GANGWON)
        assertThat(VolunteerRegions.ofSidoCode("6540000")).isEqualTo(WorkRegion.JEONBUK)
        assertThat(VolunteerRegions.ofSidoCode("9999999")).isNull()
    }
}
