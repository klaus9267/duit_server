package duit.server.domain.volunteer.service.classify

import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerTraits

/**
 * 봉사 공고 규칙 분류. 제목·본문·기관으로 [VolunteerCategory] 와 자격 표시를 정한다.
 *
 * 2026-12 의 1365 공고 9,639건·상세 974건, VMS 공고 4,295건으로 맞춘 규칙이다.
 *  - 본문의 "담당 간호사", "간호사 스테이션" 같은 직원 언급은 간호 인력 모집이 아니다 ([STAFF]).
 *  - "만 19세 이상" 같은 나이 조건은 학생 불가가 아니다. 학생 전용은 "대학생만", "재학생 한정" 처럼 봉사자를 제한하는 표현만 본다.
 *  - "학생 대상 학습지도"처럼 학생이 도움받는 쪽이면 학생 전용이 아니다.
 *  - 의료 현장은 기관 이름을 먼저 본다. 요양원·주간보호 같은 돌봄 기관은 병원 건물에 있거나 봉사 분야를 보건·의료로 골라도 돌봄이다.
 *    제목의 후원 기관("OO병원과 함께하는")·병원 동행, 장소의 길 안내("OO병원역", "보건소 옆"), 병원 건물을 빌린 급식·나눔 활동은 의료 현장이 아니다.
 *    1365 봉사 분야 "보건ㆍ의료" 는 요양원·주간보호가 주로 고르는 값이라 의료 현장 근거로 쓰지 않는다 (VMS "의료지원" 만 쓴다).
 * 규칙을 바꾸면 [VERSION] 을 올린다 — 수집이 저장된 공고를 다시 분류한다.
 */
object VolunteerClassifier {
    const val VERSION = 2

    private val NURSE_TITLE = Regex("""간호사|간호\s?(대\s?)?학생|간호\s?대학생|간호학과|간호\s?전공|간호조무사|의료인|보건\s?계열""")
    private val NURSE_BODY = Regex(
        """간호사[\s,·/]*(면허|자격|우대|모집|선생님|분들?|가능|및|,)|간호\s?(대\s?)?학생|간호\s?대학생|간호학과|간호\s?(관련\s?)?전공|간호조무사|의료인|보건\s?계열\s?(학생|전공)?|의료\s?관련\s?(학과|전공|자격)"""
    )
    private val STAFF = Regex("""[가-힣]{2,4}\s?간호사\s?\(|간호사\s?스테이션|간호사가\s?안내|담당\s?간호사""")
    private val HANDS_ON = Regex(
        """간호\s?(업무|보조|파트|봉사)|활력\s?징후|바이탈|혈압\s?(측정|체크)|혈당\s?(측정|체크|검사)|혈액\s?검사|채혈|투약|드레싱|예방\s?접종\s?(보조|지원)|진료\s?(보조|지원)|무료\s?진료|진료소|이동\s?진료|건강\s?(체크|측정)\s?(보조|지원)|응급\s?처치|심폐\s?소생술\s?(교육|강사|실습)|CPR|BLS|의료\s?봉사|의료\s?지원|욕창|석션|경관\s?영양|발\s?(톱|위생)|구강\s?(관리|위생)|간병"""
    )
    private val NEGATION = Regex("""직접\s?간호\s?[xX×]|간호\s?업무\s?(제외|불가)|의료\s?행위\s?(불가|금지|제외)|운전\s?면허""")
    private val OTHER_PROFESSION = Regex(""""?약사"?\s?(자원)?봉사|약사\s?모집|치과\s?의사|한의사|의사\s?(선생님|모집)|물리\s?치료사|미용\s?(자격|사)|이·?미용""")
    private val LICENSE = Regex("""간호사\s?(면허|자격)|면허\s?(소지|보유)|간호사\s?(선생님|봉사자|모집)|의료인\s?(만|한정)|간호사만""")
    private val STUDENT_OK = Regex("""간호\s?(대\s?)?학생|간호학과|대학생|보건\s?계열\s?학생|전공\s?학생""")
    private val STUDENT_ONLY = Regex(
        """(대학생|간호\s?(대\s?)?학생|간호학과\s?학생|재학생|대학\s?재학생)\s?(만|한정|으로\s?한정)|(대학생|간호\s?(대\s?)?학생|재학생)\s?(자원\s?)?봉사자\s?(모집|만)|대학생\s?(자원\s?)?봉사단"""
    )
    private val NURSE_PREFERRED = Regex(
        """간호사\s?(면허|자격|우대|선생님|봉사자|모집|분|가능|환영)|의료인|의료진\s?(및|과|,)?\s?(자원\s?)?봉사자|간호\s?인력"""
    )
    private val CLINICAL_ORGANIZATION = Regex(
        """병원|의료원|의원(?![가-힣])|보건소|보건지소|보건진료소|건강생활지원센터|치매안심센터|정신건강|호스피스|완화의료|암센터|국립재활원|의료재단|의학원|혈액원|건강관리협회|가족보건의원|의사회|간호협회"""
    )
    private val CLINICAL_FIELD = Regex("""의료\s?지원""")
    private val CARE_FACILITY = Regex("""요양원|요양센터|요양시설|주간보호|주야간보호|단기보호|너싱홈|실버케어|실버홈|데이케어|재가복지|노인복지센터|공동생활가정|양로""")
    private val CARE_ORGANIZATION = Regex("""${CARE_FACILITY.pattern}|노인전문|장애인|재활|발달장애|정신요양""")
    private val CARE_TASK = Regex("""식사\s?보조|식이\s?보조|목욕|이동\s?(보조|지원)|이송|휠체어|말벗|산책|활동\s?보조|체위|기저귀|일상\s?생활\s?보조|돌봄|병원\s?동행|외출\s?동행""")
    private val CAMPAIGN = Regex(
        """헌혈|금연|절주|건강\s?(캠페인|홍보|증진)|치매\s?(예방|인식|파트너)|감염\s?예방|손\s?씻기|마약\s?예방|생명\s?(존중|나눔)|장기\s?기증|자살\s?예방|심폐\s?소생술\s?홍보|건강\s?체조"""
    )
    private val NOT_VOLUNTEER_ROLE = Regex("""자원봉사\s?학교|교육생|청소년\s?(대상|교육)""")
    private val NOT_CLINICAL_PLACE = Regex("""운전\s?면허|동물\s?병원|인형\s?병원|나무\s?병원|컴퓨터\s?병원""")
    private val PARTNER = Regex("""[^\s\[\]()<>]+\s?[과와]\s?함께(하는|한|해요)?""")
    private val ESCORT = Regex("""병원\s?동행""")
    private val LANDMARK = Regex(
        """[가-힣A-Za-z0-9]*(병원|의료원|의원|보건소|보건지소)(역|\s?(앞|옆|뒤|뒷쪽|뒤쪽|건너편|맞은\s?편|오른쪽|왼쪽|근처|인근|부근|사거리|삼거리|정류장|정류소|방향))"""
    )
    private val NON_CLINICAL_ACTIVITY = Regex("""무료\s?급식|급식소|경로식당|장난감|제빵|빵\s?나눔|연탄|김장|도시락|밑반찬|아름다운\s?가게|어린이집|지역아동센터|놀이터""")

    fun classify(input: VolunteerClassificationInput): VolunteerClassification {
        val title = input.title
        val body = listOfNotNull(input.content, input.requirements, input.targetGroup).joinToString("\n")
        val text = NEGATION.replace("$title\n$body", " ")
        val staffless = NEGATION.replace(STAFF.replace(body, " "), " ")
        val organization = NOT_CLINICAL_PLACE.replace(input.organizationName, " ")
        val place = NOT_CLINICAL_PLACE.replace(LANDMARK.replace(input.place.orEmpty(), " "), " ")
        val siteTitle = NOT_CLINICAL_PLACE.replace(ESCORT.replace(PARTNER.replace(title, " "), " "), " ")
        val nonClinicalActivity = NON_CLINICAL_ACTIVITY.containsMatchIn(title)

        val nurseTarget = NURSE_TITLE.find(title) ?: NURSE_BODY.find(staffless)
        val handsOnTitle = HANDS_ON.find(title)
        val handsOnAny = HANDS_ON.find(text)
        val clinicalOrganization = CLINICAL_ORGANIZATION.find(organization)
        val careOrganization = CARE_ORGANIZATION.find(organization)
        val clinicalTitle = CLINICAL_ORGANIZATION.find(siteTitle)?.takeUnless { nonClinicalActivity }
        val careTitle = CARE_FACILITY.find(title)
        val clinicalPlace = CLINICAL_ORGANIZATION.find(place)?.takeUnless { nonClinicalActivity }
        val clinicalField = input.serviceField?.let(CLINICAL_FIELD::find)?.takeUnless { nonClinicalActivity }
        val care = CARE_ORGANIZATION.find(place) ?: CARE_TASK.find(title)
        val otherProfession = OTHER_PROFESSION.containsMatchIn(title) && nurseTarget == null
        val campaign = CAMPAIGN.find(title)

        val (category, reason) = when {
            campaign != null && handsOnTitle == null -> VolunteerCategory.HEALTH_CAMPAIGN to campaign.value
            !otherProfession && !NOT_VOLUNTEER_ROLE.containsMatchIn(title) && (nurseTarget ?: handsOnTitle) != null ->
                VolunteerCategory.NURSING to (nurseTarget ?: handsOnTitle)!!.value
            clinicalOrganization != null -> VolunteerCategory.MEDICAL_SITE to clinicalOrganization.value
            careOrganization != null -> VolunteerCategory.CARE to careOrganization.value
            clinicalTitle != null -> VolunteerCategory.MEDICAL_SITE to clinicalTitle.value
            careTitle != null -> VolunteerCategory.CARE to careTitle.value
            clinicalPlace != null -> VolunteerCategory.MEDICAL_SITE to clinicalPlace.value
            input.medicalCenter && !nonClinicalActivity -> VolunteerCategory.MEDICAL_SITE to "보건의료 센터"
            clinicalField != null -> VolunteerCategory.MEDICAL_SITE to clinicalField.value
            care != null -> VolunteerCategory.CARE to care.value
            else -> VolunteerCategory.OTHER to null
        }

        val studentWelcome = STUDENT_OK.containsMatchIn(text)
        val traits = VolunteerTraits(
            licenseRequired = LICENSE.containsMatchIn(text) && !studentWelcome,
            studentOnly = STUDENT_ONLY.containsMatchIn(text),
            youthOnly = isYouthOnly(input),
            nursePreferred = NURSE_PREFERRED.containsMatchIn(STAFF.replace(text, " ")) || title.contains("간호사"),
            studentWelcome = studentWelcome,
            patientContact = handsOnAny != null || CARE_TASK.containsMatchIn(text),
        )
        return VolunteerClassification(category, traits, reason)
    }

    /** 성인은 안 되고 청소년만 되거나, 나이 상한이 성인 전이다 */
    private fun isYouthOnly(input: VolunteerClassificationInput): Boolean =
        (input.adultAllowed == false && input.youthAllowed == true) ||
            (input.maxAge != null && input.maxAge < ADULT_AGE)

    private const val ADULT_AGE = 19
}

data class VolunteerClassificationInput(
    val title: String,
    val organizationName: String,
    val content: String? = null,
    val place: String? = null,
    val serviceField: String? = null,
    val requirements: String? = null,
    val targetGroup: String? = null,
    /** VMS 센터 종류가 보건의료다 */
    val medicalCenter: Boolean = false,
    val adultAllowed: Boolean? = null,
    val youthAllowed: Boolean? = null,
    val maxAge: Int? = null,
)

data class VolunteerClassification(
    val category: VolunteerCategory,
    val traits: VolunteerTraits,
    val reason: String?,
)
