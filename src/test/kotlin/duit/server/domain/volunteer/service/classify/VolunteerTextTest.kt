package duit.server.domain.volunteer.service.classify

import duit.server.domain.volunteer.entity.VolunteerSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class VolunteerTextTest {

    @Nested
    @DisplayName("제목 키 — 회차 표현을 지워 같은 봉사의 회차를 묶는다")
    inner class TitleKey {
        @Test
        fun `날짜·요일·시간대·차수가 달라도 같은 키`() {
            val keys = listOf(
                "[12월] 병동 환자 식사보조 자원봉사자 모집 (월요일 오전반)",
                "[1월] 병동 환자 식사보조 자원봉사자 모집 (수요일 오후반)",
                "2027년 1/15 병동 환자 식사보조 봉사 3차",
                "병동 환자 식사보조 자원봉사 모집 - 토요반",
            ).map(VolunteerText::titleKey)

            assertThat(keys.toSet()).containsExactly("병동환자식사보조")
        }

        @Test
        fun `흔한 낱말을 지우고 남은 핵심이 너무 짧으면 전체 제목을 쓴다`() {
            assertThat(VolunteerText.titleKey("외래 자원봉사자 모집")).isEqualTo("외래자원봉사자모집")
        }

        @Test
        fun `회차 표현뿐인 제목은 원래 글자를 쓴다`() {
            assertThat(VolunteerText.titleKey("12월 3일")).isNotEmpty()
        }
    }

    @Nested
    @DisplayName("기관 키 — 법인 접두어·대학교 표기를 맞춘다")
    inner class OrganizationKey {
        @Test
        fun `법인·재단 접두어와 대학교병원 표기를 맞춘다`() {
            assertThat(VolunteerText.organizationKey("학교법인 가톨릭학원 서울성모병원")).isEqualTo("가톨릭학원서울성모병원")
            assertThat(VolunteerText.organizationKey("서울대학교병원")).isEqualTo(VolunteerText.organizationKey("서울대병원"))
            assertThat(VolunteerText.organizationKey("의료법인 길의료재단 길병원")).isEqualTo("길병원")
            assertThat(VolunteerText.organizationKey("서울특별시 보라매병원")).isEqualTo("서울시보라매병원")
        }

        @Test
        fun `한쪽이 다른 쪽을 품으면 같은 기관`() {
            assertThat(VolunteerText.sameOrganization("서울대학교병원", "서울대병원 자원봉사센터")).isTrue()
            assertThat(VolunteerText.sameOrganization("서울대병원", "부산대병원")).isFalse()
            assertThat(VolunteerText.sameOrganization("가", "가나다병원")).isFalse()
        }

        @Test
        fun `앞 괄호(법인 표시)는 지우고 뒤 괄호(지점·시설 이름)는 남긴다`() {
            assertThat(VolunteerText.organizationKey("(사)행복창조 마포구4호점우리동네키움센터")).isEqualTo("행복창조마포구4호점우리동네키움센터")
            assertThat(VolunteerText.organizationKey("천안시다함께돌봄센터(15호점)")).isEqualTo(VolunteerText.organizationKey("천안시다함께돌봄센터15호점"))
            assertThat(VolunteerText.organizationKey("다함께돌봄센터(범어)")).isNotEqualTo(VolunteerText.organizationKey("다함께돌봄센터(복사골문화센터)"))
            assertThat(VolunteerText.organizationKey("[구세군자선냄비본부]")).isEqualTo("구세군자선냄비본부")
            assertThat(VolunteerText.sameOrganization("청주시 도서관평생학습본부(청주가로수도서관)", "청주가로수도서관")).isTrue()
            assertThat(VolunteerText.sameOrganization("다함께돌봄센터(복사골문화센터)", "강서구다함께돌봄센터 5호점")).isFalse()
        }

        @Test
        fun `지점 번호가 서로 다르면 다른 지점`() {
            assertThat(VolunteerText.differentBranch(listOf("천안시다함께돌봄센터13호점"), listOf("천안시다함께돌봄센터(15호점)"))).isTrue()
            assertThat(VolunteerText.differentBranch(listOf("마포구4호점우리동네키움센터"), listOf("(사)행복창조 마포구4호점우리동네키움센터"))).isFalse()
            assertThat(VolunteerText.differentBranch(listOf("다함께돌봄센터"), listOf("강서구다함께돌봄센터 5호점"))).isFalse()
        }

        @Test
        fun `도로명 주소 키는 도로명과 건물번호`() {
            assertThat(VolunteerText.addressKey("대구광역시 서구 달서로 224-5, 3층 사랑의빵나눔터")).isEqualTo("달서로224-5")
            assertThat(VolunteerText.addressKey("대구 서구 달서로 224-5 (비산동) 3층")).isEqualTo("달서로224-5")
            assertThat(VolunteerText.addressKey("경기도 수원시 장안구 정자천로134번길 34 (정자동)")).isEqualTo("정자천로134번길34")
            assertThat(VolunteerText.addressKey("대구제2빙상장(대구 동구 이노밸리로 36길 7)")).isEqualTo("이노밸리로36길7")
            assertThat(VolunteerText.addressKey("사랑의빵나눔터 지도보기")).isNull()
            assertThat(VolunteerText.addressKey("세종대로 3층")).isNull()
            assertThat(VolunteerText.addressKey(null)).isNull()
        }

        @Test
        fun `회차 키는 출처·기관·제목 키를 잇는다`() {
            assertThat(VolunteerText.seriesKey(VolunteerSource.VMS, "서울대학교병원", "[12월] 외래 안내 봉사"))
                .isEqualTo("VMS|서울대병원|외래안내")
        }
    }

    @Nested
    @DisplayName("본문 키 — AI 정리를 회차끼리 나눠 쓴다")
    inner class ContentKey {
        @Test
        fun `날짜·시간만 다른 본문은 같은 키`() {
            val first = VolunteerText.contentKey("서울대병원", "[12월] 외래 안내", listOf("12월 3일 09:00~12:00 외래 접수 안내", null))
            val second = VolunteerText.contentKey("서울대학교병원", "[1월] 외래 안내", listOf("1월 7일 13:00~17:00 외래 접수 안내", ""))

            assertThat(first).hasSize(64).isEqualTo(second)
        }

        @Test
        fun `내용이 다르면 다른 키, 본문이 없으면 null`() {
            val guide = VolunteerText.contentKey("서울대병원", "외래 안내", listOf("외래 접수 안내"))
            val meal = VolunteerText.contentKey("서울대병원", "외래 안내", listOf("병동 식사 보조"))

            assertThat(guide).isNotEqualTo(meal)
            assertThat(VolunteerText.contentKey("서울대병원", "외래 안내", listOf(null, " "))).isNull()
        }
    }

    @Test
    fun `HTML 을 줄바꿈을 살린 평문으로`() {
        assertThat(VolunteerText.plain("<p>첫 줄&nbsp;입니다</p><p>둘째 &amp; 셋째<br/>넷째</p>"))
            .isEqualTo("첫 줄 입니다\n둘째 & 셋째\n넷째")
        assertThat(VolunteerText.plain("<p> </p>")).isNull()
    }

    @Test
    fun `본문 속 이메일을 가린다`() {
        assertThat(VolunteerText.maskEmails("문의: volunteer.team@hospital.or.kr 또는 전화"))
            .isEqualTo("문의: [이메일] 또는 전화")
    }

    @Test
    fun `두 번 감싼 엔티티를 푼다`() {
        assertThat(VolunteerText.unescape("&amp;#39;사랑&amp;#39; 나눔 &#40;1차&#41;")).isEqualTo("'사랑' 나눔 (1차)")
    }
}
