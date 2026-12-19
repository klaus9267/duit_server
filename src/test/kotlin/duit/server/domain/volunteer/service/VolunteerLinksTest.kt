package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.entity.VolunteerSource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class VolunteerLinksTest {

    @Test
    fun `1365 공고 링크의 공고 번호`() {
        assertThat(VolunteerLinks.postingOf("https://www.1365.go.kr/vols/P9210/partcptn/timeCptn.do?type=show&progrmRegistNo=3516760"))
            .isEqualTo(VolunteerSource.V1365 to "3516760")
    }

    @Test
    fun `VMS 공고 링크는 seq 위치가 달라도 안다`() {
        assertThat(VolunteerLinks.postingOf("https://www.vms.or.kr/partspace/recruitView.do?&seq=500122"))
            .isEqualTo(VolunteerSource.VMS to "500122")
        assertThat(VolunteerLinks.postingOf("https://vms.or.kr/partspace/recruitView.do?area=0101&seq=500122&queryString=x"))
            .isEqualTo(VolunteerSource.VMS to "500122")
    }

    @Test
    fun `다른 링크는 null`() {
        assertThat(VolunteerLinks.postingOf("https://www.snuh.org/volunteer?seq=3")).isNull()
        assertThat(VolunteerLinks.postingOf(null)).isNull()
        assertThat(VolunteerLinks.postingOf(" ")).isNull()
    }
}
