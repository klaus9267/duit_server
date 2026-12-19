package duit.server.domain.job.service

import duit.server.domain.job.service.WorkAddressNormalizer.BuildingNumber
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("WorkAddressNormalizer 근무지 주소 정리")
class WorkAddressNormalizerTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(
        delimiter = '|',
        value = [
            "(36681)  경상북도 안동시 퇴계로 220-14, 간호전문 데이케어센터 (안막동)|경상북도 안동시 퇴계로 220-14",
            "(50315)  경상남도 창녕군 고암면 상대2길 16|경상남도 창녕군 고암면 상대2길 16",
            "(16904)  경기도 용인시 기흥구 용구대로2518번길 15, 5층 (보정동)|경기도 용인시 기흥구 용구대로2518번길 15",
            // 괄호 안 쉼표에서 잘려 닫는 괄호가 없어지는 경우
            "(26415)  강원특별자치도 원주시 남원로 528-31 (단구동, 하우스)|강원특별자치도 원주시 남원로 528-31",
            // 번길 앞의 도로명 숫자를 건물번호로 오인하지 않는다
            "(58579)  전남광주통합특별시 무안군 삼향읍 남악로250번길 59-3 0|전남광주통합특별시 무안군 삼향읍 남악로250번길 59-3",
            // 도로명 뒤 군더더기
            "(44000)  울산광역시 남구 중앙로 228 (신정동) 울들병원|울산광역시 남구 중앙로 228",
            // 법정동이 도로명 앞에 붙은 경우
            "(55054)  전북특별자치도 전주시 완산구 효자동1가 용머리로 77, 요양병원 (효자동1가)|전북특별자치도 전주시 완산구 효자동1가 용머리로 77",
            "(51356)  경상남도 창원시 마산회원구 3・15대로 850, 요양원|경상남도 창원시 마산회원구 3・15대로 850",
            "(04524)  서울특별시 중구 세종대로 지하 2|서울특별시 중구 세종대로 지하 2",
            // 도로명이 없으면 괄호·끝 문장부호만 정리
            "(12345)  경기도 어딘가시 무슨동 123-4 (참고) -|경기도 어딘가시 무슨동 123-4",
            // 검색 API 가 거부하는 특수문자
            "부산광역시 해운대구 [센텀]동로 9|부산광역시 해운대구 센텀 동로 9",
        ]
    )
    fun normalizes(raw: String, expected: String) {
        assertEquals(expected, WorkAddressNormalizer.normalize(raw))
    }

    @Test
    @DisplayName("비어 있으면 null")
    fun blankIsNull() {
        assertNull(WorkAddressNormalizer.normalize(null))
        assertNull(WorkAddressNormalizer.normalize("   "))
        assertNull(WorkAddressNormalizer.normalize("(12345) "))
    }

    @Test
    @DisplayName("주소 끝의 건물번호를 본번·부번으로 읽는다")
    fun readsBuildingNumber() {
        assertEquals(BuildingNumber(220, 14), WorkAddressNormalizer.buildingNumber("경상북도 안동시 퇴계로 220-14"))
        assertEquals(BuildingNumber(16, 0), WorkAddressNormalizer.buildingNumber("경상남도 창녕군 고암면 상대2길 16"))
        assertEquals(BuildingNumber(2, 0), WorkAddressNormalizer.buildingNumber("서울특별시 중구 세종대로 지하 2"))
        assertNull(WorkAddressNormalizer.buildingNumber("서울특별시 중구 세종대로"))
    }
}
