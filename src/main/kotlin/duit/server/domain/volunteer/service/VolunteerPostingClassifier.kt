package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerCenter
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.service.classify.VolunteerClassification
import duit.server.domain.volunteer.service.classify.VolunteerClassificationInput
import duit.server.domain.volunteer.service.classify.VolunteerClassifier
import duit.server.domain.volunteer.service.classify.VolunteerText

/** 공고·목록 행을 규칙 분류기 입력으로 옮긴다 */
object VolunteerPostingClassifier {

    fun classify(listing: VolunteerListing, centers: Map<String, VolunteerCenter>): VolunteerClassification =
        VolunteerClassifier.classify(
            VolunteerClassificationInput(
                title = listing.title,
                organizationName = organizationText(listing.organizationName, listing.registrantName),
                place = listing.place,
                serviceField = listing.serviceField,
                medicalCenter = isMedical(listing.registrantCode, listing.requestCode, centers),
                adultAllowed = listing.adultAllowed,
                youthAllowed = listing.youthAllowed,
            )
        )

    /** 공고를 지금 값으로 다시 분류하고, 본문이 있으면 AI 요약 키를 정한다 */
    fun classify(posting: VolunteerPosting, center: VolunteerCenter?) {
        val result = VolunteerClassifier.classify(
            VolunteerClassificationInput(
                title = posting.title,
                organizationName = organizationText(posting.organizationName, posting.registrantName),
                content = posting.content,
                place = posting.place,
                serviceField = posting.serviceField,
                requirements = posting.requirements,
                targetGroup = posting.targetGroup,
                medicalCenter = center?.isMedical == true,
                adultAllowed = posting.adultAllowed,
                youthAllowed = posting.youthAllowed,
                maxAge = posting.maxAge,
            )
        )
        posting.classify(result.category, result.traits, result.reason, VolunteerClassifier.VERSION)
        posting.changeContentKey(
            VolunteerText.contentKey(
                posting.organizationName,
                posting.title,
                listOf(posting.content, posting.requirements, posting.targetGroup, posting.preTraining),
            )
        )
    }

    private fun organizationText(organizationName: String, registrantName: String?): String =
        listOfNotNull(organizationName, registrantName).distinct().joinToString(" ")

    private fun isMedical(registrantCode: String?, requestCode: String?, centers: Map<String, VolunteerCenter>): Boolean =
        listOfNotNull(registrantCode, requestCode).any { centers[it]?.isMedical == true }
}
