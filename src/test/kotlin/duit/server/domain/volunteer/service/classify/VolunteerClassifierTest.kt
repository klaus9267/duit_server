package duit.server.domain.volunteer.service.classify

import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEligibility
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class VolunteerClassifierTest {

    private fun classify(
        title: String,
        organization: String = "행복나눔복지관",
        content: String? = null,
        place: String? = null,
        requirements: String? = null,
        serviceField: String? = null,
        medicalCenter: Boolean = false,
        adultAllowed: Boolean? = null,
        youthAllowed: Boolean? = null,
        maxAge: Int? = null,
    ) = VolunteerClassifier.classify(
        VolunteerClassificationInput(
            title = title,
            organizationName = organization,
            content = content,
            place = place,
            requirements = requirements,
            serviceField = serviceField,
            medicalCenter = medicalCenter,
            adultAllowed = adultAllowed,
            youthAllowed = youthAllowed,
            maxAge = maxAge,
        )
    )

    @Nested
    @DisplayName("분류")
    inner class Category {
        @Test
        fun `간호 인력을 찾는 봉사는 간호 역량`() {
            assertThat(classify("독거 어르신 건강체크 간호사 봉사자 모집").category).isEqualTo(VolunteerCategory.NURSING)
            assertThat(classify("혈압·혈당 측정 봉사").category).isEqualTo(VolunteerCategory.NURSING)
            assertThat(classify("주말 나눔 행사", content = "간호학과 학생 봉사자를 모집합니다").category)
                .isEqualTo(VolunteerCategory.NURSING)
        }

        @Test
        fun `본문의 병동 담당 간호사 안내는 간호 인력 모집이 아니다`() {
            val result = classify("외래 길 안내", organization = "서울대학교병원", content = "담당 간호사가 안내합니다")
            assertThat(result.category).isEqualTo(VolunteerCategory.MEDICAL_SITE)
        }

        @Test
        fun `병원·보건소 봉사는 의료 현장`() {
            assertThat(classify("외래 접수 안내 봉사", organization = "서울대학교병원").category).isEqualTo(VolunteerCategory.MEDICAL_SITE)
            assertThat(classify("센터 행정 보조", medicalCenter = true).category).isEqualTo(VolunteerCategory.MEDICAL_SITE)
        }

        @Test
        fun `병원이란 말이 들어가도 의료기관이 아니면 의료 현장이 아니다`() {
            assertThat(classify("유기견 산책 봉사", organization = "행복동물병원").category).isNotEqualTo(VolunteerCategory.MEDICAL_SITE)
        }

        @Test
        fun `병원이 아닌 기관이 병원·보건소에서 하는 봉사는 의료 현장`() {
            assertThat(classify("[화,목/ 오전] 키오스크 사용 및 진료실 안내", organization = "인천광역시 미추홀구", place = "현대유비스병원 1층 로비").category)
                .isEqualTo(VolunteerCategory.MEDICAL_SITE)
            assertThat(classify("한결요양병원 웃음치료, 음악치료 자원봉사자 모집", organization = "달서구자원봉사센터").category)
                .isEqualTo(VolunteerCategory.MEDICAL_SITE)
        }

        @Test
        fun `제목의 후원 기관 이름은 봉사 장소가 아니다`() {
            val result = classify("※ 구병원과 함께하는 사랑의 빵 나눔 ※", organization = "사랑의빵나눔터", place = "대구광역시 서구 달서로 224-5, 3층 사랑의빵나눔터")
            assertThat(result.category).isEqualTo(VolunteerCategory.OTHER)
        }

        @Test
        fun `병원 동행은 돌봄`() {
            assertThat(classify("독거어르신 병원동행 및 청소 도움", organization = "건강100세재가복지센터", place = "독거어르신 댁").category)
                .isEqualTo(VolunteerCategory.CARE)
            assertThat(classify("병원동행 및 차량지원", organization = "다누리복지센터").category).isEqualTo(VolunteerCategory.CARE)
        }

        @Test
        fun `장소의 길 안내에 나온 병원·보건소는 봉사 장소가 아니다`() {
            assertThat(classify("아름다운가게 활동지원", organization = "아름다운가게 원주일산점", place = "아름다운가게 원주일산점 ( 보건소 옆 1층)").category)
                .isEqualTo(VolunteerCategory.OTHER)
            assertThat(classify("초등학생 학습 보조", organization = "가락2동키움센터", place = "가락2동키움센터(오금역 5분) (경찰병원역 5분)").category)
                .isEqualTo(VolunteerCategory.OTHER)
        }

        @Test
        fun `병원·보건소 건물을 빌린 급식·나눔 활동은 의료 현장이 아니다`() {
            val result = classify("(8시~14시) 무료급식소 봉사자 모집", organization = "김해시종합사회복지관", place = "김해시종합사회복지관 인제경로식당 (김해시보건소 1층)")
            assertThat(result.category).isEqualTo(VolunteerCategory.OTHER)
        }

        @Test
        fun `돌봄 기관은 병원 건물에 있어도 돌봄`() {
            val result = classify(
                "어르신들 대상 미용봉사 모집합니다",
                organization = "더사랑주야간보호센터",
                place = "경기도 용인시 기흥구 흥덕1로79번길 24 (영덕동, 굿모닝 요양병원) 2층 더사랑주야간보호센터",
            )
            assertThat(result.category).isEqualTo(VolunteerCategory.CARE)
            assertThat(classify("11-20 연세노인전문요양원 헤어커트 이·미용 재능기부", organization = "인천광역시 부평구", place = "연세노인전문요양병원").category)
                .isEqualTo(VolunteerCategory.CARE)
        }

        @Test
        fun `1365 보건·의료 분야만으로는 의료 현장이 아니다`() {
            assertThat(classify("어르신 활동 보조", organization = "나이팅게일데이케어센터", serviceField = "보건ㆍ의료").category)
                .isEqualTo(VolunteerCategory.CARE)
            assertThat(classify("어르신 대상 이미용 봉사", organization = "행복플러스복지센터", serviceField = "보건ㆍ의료").category)
                .isEqualTo(VolunteerCategory.OTHER)
            assertThat(classify("이용인 약물교육 및 건강상담 전문자원봉사자 모집", organization = "운보원", serviceField = "전문봉사 - 의료지원").category)
                .isEqualTo(VolunteerCategory.MEDICAL_SITE)
        }

        @Test
        fun `직업재활원은 병원이 아니다`() {
            assertThat(classify("장애인 일손돕기(오전)", organization = "부산직업재활원").category).isEqualTo(VolunteerCategory.CARE)
            assertThat(classify("장애체험 업무보조", organization = "국립재활원").category).isEqualTo(VolunteerCategory.MEDICAL_SITE)
        }

        @Test
        fun `헌혈·금연 캠페인은 건강 캠페인`() {
            assertThat(classify("사랑의 헌혈 캠페인 봉사자 모집").category).isEqualTo(VolunteerCategory.HEALTH_CAMPAIGN)
        }

        @Test
        fun `요양원·돌봄 봉사는 돌봄`() {
            assertThat(classify("어르신 말벗 봉사", organization = "사랑요양원").category).isEqualTo(VolunteerCategory.CARE)
        }

        @Test
        fun `그 밖은 기타`() {
            assertThat(classify("하천 환경 정화 활동").category).isEqualTo(VolunteerCategory.OTHER)
        }

        @Test
        fun `다른 면허직 봉사는 간호 역량이 아니다`() {
            assertThat(classify("약사 봉사 모집", organization = "행복약국").category).isNotEqualTo(VolunteerCategory.NURSING)
        }
    }

    @Nested
    @DisplayName("자격")
    inner class Traits {
        @Test
        fun `간호사 면허가 필요하면 간호학생은 지원할 수 없다`() {
            val traits = classify("방문 간호 봉사", requirements = "간호사 면허 소지자").traits

            assertThat(traits.licenseRequired).isTrue()
            assertThat(traits.allows(VolunteerEligibility.NURSING_STUDENT)).isFalse()
            assertThat(traits.allows(VolunteerEligibility.NURSE)).isTrue()
        }

        @Test
        fun `학생도 받으면 면허 필요로 보지 않는다`() {
            val traits = classify("건강 체크 봉사", requirements = "간호사 면허 소지자 또는 간호학과 학생").traits

            assertThat(traits.licenseRequired).isFalse()
            assertThat(traits.studentWelcome).isTrue()
            assertThat(traits.allows(VolunteerEligibility.NURSING_STUDENT)).isTrue()
        }

        @Test
        fun `청소년만 받는 봉사는 누구에게도 맞지 않는다`() {
            assertThat(classify("청소년 봉사", adultAllowed = false, youthAllowed = true).traits.youthOnly).isTrue()
            assertThat(classify("청소년 봉사", maxAge = 18).traits.allows(VolunteerEligibility.ALL)).isFalse()
            assertThat(classify("어르신 봉사", adultAllowed = true, youthAllowed = true).traits.youthOnly).isFalse()
        }

        @Test
        fun `식사 보조·이동 보조는 환자 접촉`() {
            assertThat(classify("병동 식사 보조", organization = "서울대학교병원").traits.patientContact).isTrue()
            assertThat(classify("외래 서류 정리", organization = "서울대학교병원").traits.patientContact).isFalse()
        }
    }
}
