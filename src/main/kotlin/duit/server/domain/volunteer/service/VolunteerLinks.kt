package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.entity.VolunteerSource

/**
 * 링크 속 출처 공고 번호. DU-IT 행사 링크가 1365·VMS 공고를 가리키면 그 공고와 같은 봉사다.
 * 링크 모양은 여러 가지다: `progrmRegistNo=3516760`, `recruitView.do?&seq=500122`, `seq=500122&queryString=...`
 */
object VolunteerLinks {
    private val V1365_ID = Regex("""1365\.go\.kr\S*?[?&]progrmRegistNo=(\d+)""")
    private val VMS_ID = Regex("""vms\.or\.kr\S*?[?&]seq=(\d+)""")

    fun postingOf(url: String?): Pair<VolunteerSource, String>? {
        if (url.isNullOrBlank()) return null
        V1365_ID.find(url)?.let { return VolunteerSource.V1365 to it.groupValues[1] }
        VMS_ID.find(url)?.let { return VolunteerSource.VMS to it.groupValues[1] }
        return null
    }
}
