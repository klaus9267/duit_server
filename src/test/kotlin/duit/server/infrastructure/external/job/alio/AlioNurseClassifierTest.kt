package duit.server.infrastructure.external.job.alio

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** 예시는 모두 2026-11 잡알리오 실제 공고에서 가져왔다 */
@DisplayName("AlioNurseClassifier 단위 테스트")
class AlioNurseClassifierTest {

    private fun isNurse(title: String, qualification: String? = null) =
        AlioNurseClassifier.isNurseRecruitment(title, qualification)

    @Nested
    @DisplayName("제목")
    inner class TitleTests {

        @Test
        fun `제목에 간호사 간호직 신규간호가 있으면 간호사 공고다`() {
            assertThat(isNurse("2027년 신규간호사(간호직 6급, 간호부) 채용 공고")).isTrue()
            assertThat(isNurse("[울산혈액원] 비정규직 초단시간 간호사 모집 공고")).isTrue()
            assertThat(isNurse("서울대학교치과병원 촉탁간호직(병동, 수술장) 채용 공고")).isTrue()
            assertThat(isNurse("칠곡경북대학교병원 2026년 11월 2차 임시직원 채용공고(약사, 간호사, 청소)")).isTrue()
        }

        @Test
        fun `간호조무사 간호업무보조 간호학과 간호부 소속 직무는 간호사 공고가 아니다`() {
            assertThat(isNurse("무기계약직 간호조무사(간호부-인력풀) 채용 공고")).isFalse()
            assertThat(isNurse("[울산병원] 의료직 7급(간호조무사) 채용 공고")).isFalse()
            assertThat(isNurse("업무지원직 병동지원-보훈제한경쟁(간호부) 채용 공고")).isFalse()
            assertThat(isNurse("화순전남대학교병원 간호업무보조 채용")).isFalse()
            assertThat(isNurse("간호학과 교수 초빙 공고")).isFalse()
        }
    }

    @Nested
    @DisplayName("신청자격")
    inner class QualificationTests {

        @Test
        fun `제목에 없어도 신청자격에 간호사 면허가 필수인 직무가 있으면 간호사 공고다`() {
            assertThat(
                isNurse(
                    "2026-48(체외순환사) 채용 공고",
                    "ㅇ 임용일부터 근무가 가능한 자\r\n\r\n[간호직(체외순환사)]\r\nㅇ 아래 요건을 모두 만족하는 자\r\n- 간호사 면허 소지자",
                )
            ).isTrue()
            assertThat(
                isNurse(
                    "2026년 11월 충북대학교병원 기간제근무자 모집 공고",
                    "- 야간전담약사(약제부)\r\n분야별 공고문 참고\r\n\r\n- 일반간호사(임상시험센터)\r\n분야별 공고문 참고",
                )
            ).isTrue()
            assertThat(
                isNurse(
                    "한국사회보장정보원 2026년도 제4차 직원 채용공고",
                    "- (행정다급, 보건관리자)\r\n1.  「간호법」에 따른 간호사로서 간호사 관련 경력 2년 이상인 자",
                )
            ).isTrue()
        }

        @Test
        fun `우대 조건의 간호사 면허는 간호사 공고로 보지 않는다`() {
            assertThat(
                isNurse(
                    "계약직 연구원(호흡기내과) 채용 공고",
                    "[필수]\r\n·보건 관련 학사학위 소지자\r\n[우대]\r\n·간호사 면허 소지자",
                )
            ).isFalse()
        }

        @Test
        fun `다른 자격과 나란히 놓인 대체 자격의 간호사는 간호사 공고로 보지 않는다`() {
            assertThat(
                isNurse(
                    "무기계약직 전문상담사(치매상담팀) 채용 공고",
                    "·다음 자격(면허) 중 1가지 이상 취득 후 3년 이상 근무경력이 있는 자\r\n  - 사회복지사 1급, 간호사, 정신건강전문요원 2급 이상",
                )
            ).isFalse()
            assertThat(
                isNurse(
                    "[대한적십자사 충남지사] 2026년도 사무직(재난심리직무) 채용 공고",
                    "[필수자격]\r\n1. 심리학 학사 학위 이상을 취득한 자, 간호사 면허소지자, 사회복지사 2급 이상 자격 소지자",
                )
            ).isFalse()
            assertThat(
                isNurse(
                    "2026년도 한국고용정보원 2차 계약직(대체인력) 채용 공고",
                    "[산업안전보건법 제21조 보건관리자의 자격]\r\n1. 법 제143조제1항에 따른 산업보건지도사 자격을 가진 사람\r\n" +
                        "2. 「의료법」에 따른 의사\r\n3. 「의료법」에 따른 간호사",
                )
            ).isFalse()
        }

        @Test
        fun `간호조무사 자격만 있으면 간호사 공고가 아니다`() {
            assertThat(
                isNurse(
                    "[울산병원] 의료직 7급 채용 공고",
                    "ㅇ 채용직군별 자격요건\r\n- 일반전형: 간호조무사 자격증 소지자",
                )
            ).isFalse()
        }
    }
}
