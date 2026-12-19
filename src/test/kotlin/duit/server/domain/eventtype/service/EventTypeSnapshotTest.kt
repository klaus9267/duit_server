package duit.server.domain.eventtype.service

import duit.server.support.fixture.EventTypeFixtures
import duit.server.support.fixture.EventTypeFixtures.INTERNSHIP
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("행사 유형 목록 스냅숏")
class EventTypeSnapshotTest {

    private val snapshot = EventTypeFixtures.snapshot(INTERNSHIP)

    @Test
    fun `보여 줄 순서는 displayOrder, 같으면 코드 순이다`() {
        val shuffled = EventTypeSnapshot(
            listOf(
                INTERNSHIP.copy(code = "B_TYPE", name = "비", displayOrder = 5),
                INTERNSHIP.copy(code = "A_TYPE", name = "에이", displayOrder = 5),
                INTERNSHIP.copy(code = "FIRST", name = "처음", displayOrder = 1),
            ),
        )

        assertThat(shuffled.types.map { it.code }).containsExactly("FIRST", "A_TYPE", "B_TYPE")
        assertThat(snapshot.types.map { it.code }).containsSubsequence("TRAINING", "INTERNSHIP", "SUPPORTERS", "ETC")
    }

    @Test
    fun `새 유형은 옛 앱에 대체 유형으로, 이름은 실제 이름으로 나간다`() {
        assertThat(snapshot.legacyCodeOf("INTERNSHIP")).isEqualTo("TRAINING")
        assertThat(snapshot.nameOf("INTERNSHIP")).isEqualTo("인턴십·수련")
        assertThat(snapshot.legacyCodeOf("CONFERENCE")).isEqualTo("CONFERENCE")
    }

    @Test
    fun `목록에 없는 코드는 기타로 다룬다 (기본 유형 코드는 그대로)`() {
        assertThat(snapshot.nameOf("UNKNOWN_TYPE")).isEqualTo("기타")
        assertThat(snapshot.legacyCodeOf("UNKNOWN_TYPE")).isEqualTo("ETC")
        assertThat(EventTypeSnapshot(emptyList()).legacyCodeOf("SEMINAR")).isEqualTo("SEMINAR")
        assertThat(EventTypeSnapshot(emptyList()).nameOf("SEMINAR")).isEqualTo("기타")
    }

    @Test
    fun `옛 앱의 유형 필터는 그 유형과 그 유형으로 보이는 새 유형을 고른다`() {
        assertThat(snapshot.matchingLegacyFilter(listOf("TRAINING"))).containsExactlyInAnyOrder("TRAINING", "INTERNSHIP")
        assertThat(snapshot.matchingLegacyFilter(listOf("SEMINAR", "WEBINAR"))).containsExactlyInAnyOrder("SEMINAR", "WEBINAR")
        assertThat(snapshot.matchingLegacyFilter(listOf("INTERNSHIP"))).containsExactly("INTERNSHIP")
        assertThat(snapshot.matchingLegacyFilter(listOf("NOPE"))).isEmpty()
        assertThat(snapshot.matchingLegacyFilter(emptyList())).isEmpty()
    }

    @Test
    fun `새 클라이언트의 유형 필터는 목록에 있는 코드만 남긴다`() {
        assertThat(snapshot.existing(listOf("INTERNSHIP", "NOPE", "ETC"))).containsExactly("INTERNSHIP", "ETC")
    }

    @Test
    fun `ETag 는 내용이 같으면 같고, 이름·설명·순서·대체 유형 중 하나라도 바뀌면 달라진다`() {
        val same = EventTypeFixtures.snapshot(INTERNSHIP)
        val variants = listOf(
            INTERNSHIP.copy(name = "인턴십"),
            INTERNSHIP.copy(description = "다른 설명"),
            INTERNSHIP.copy(displayOrder = 96),
            INTERNSHIP.copy(legacyCode = "EDUCATION"),
        ).map { EventTypeFixtures.snapshot(it).etag }

        assertThat(snapshot.etag).isEqualTo(same.etag).matches("\"[0-9a-f]{32}\"")
        assertThat(variants).doesNotContain(snapshot.etag).doesNotHaveDuplicates()
        assertThat(EventTypeFixtures.snapshot().etag).isNotEqualTo(snapshot.etag)
    }

    @Test
    fun `ETag 는 필드 경계가 섞이지 않는다`() {
        val a = EventTypeSnapshot(listOf(INTERNSHIP.copy(name = "ab", description = "c")))
        val b = EventTypeSnapshot(listOf(INTERNSHIP.copy(name = "a", description = "bc")))

        assertThat(a.etag).isNotEqualTo(b.etag)
    }
}
