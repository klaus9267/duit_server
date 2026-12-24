package duit.server.domain.job.reading

import duit.server.domain.job.entity.FacilityType

/** 회사 이름·공고 제목·업종으로 기관 종류를 가린다. 앱의 `facility_type.dart` 와 같은 규칙이다 */
internal object FacilityTypeReader {

    // 공고에 병원이라는 말이 있어도 병원이 아니다
    private val notHospital = appRegex("이송단|구급차|응급환자이송|동물 ?병원")
    private val elderlyHospital = appRegex("요양 ?병원|노인병원|노인전문병원")
    private val hospital = appRegex("병원|의원|의료원|의학원|암센터|혈액원|보건소")

    // 업종은 보건·요양일 수 있지만 어느 쪽도 아니다
    private val neither = appRegex("교육원|간호학원|산후조리원")
    private val medicalIndustry = appRegex("병원|의원|의료업|보건업")
    private val careFacility = appRegex("요양원|요양센터|복지|재가|주간보호|주야간|데이케어|방문|실버|양로|케어|노인")
    private val careIndustry = appRegex("노인|복지|요양")

    fun read(company: String, title: String, industry: String): FacilityType {
        val text = "$company $title"
        if (notHospital.found(text)) return FacilityType.OTHER
        if (elderlyHospital.found(text) || "요양 병원" in industry) return FacilityType.CARE_HOSPITAL
        if (hospital.found(text)) return FacilityType.HOSPITAL
        if (neither.found(text)) return FacilityType.OTHER
        val looksLikeCare = careFacility.found(text)
        if (medicalIndustry.found(industry) && !looksLikeCare) return FacilityType.HOSPITAL
        return if (looksLikeCare || careIndustry.found(industry)) FacilityType.CARE_FACILITY else FacilityType.OTHER
    }
}
