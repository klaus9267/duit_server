package duit.server.domain.sync.service

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("전해 주기만 하는 종류")
class SyncDocumentTypesTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var syncLedger: SyncLedger

    private var userId: Long = 0

    @BeforeEach
    fun setUp() {
        val user = TestFixtures.user().also(entityManager::persist)
        entityManager.flush()
        userId = user.id!!
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '`',
        textBlock = """
            dutySpaceSettings | main       | {"role":"STUDENT","opensFirst":true}
            dutyMonths        | 2026-12    | {"wishDeadline":"2026-12-10"}
            decorDays         | 2026-12-24 | {"sticker":"tree","tapePattern":"stripe","tapeDays":3,"tapeText":"강릉 여행 🌊"}
            decorDays         | 2026-12-25 | {"sticker":"my12","tapePattern":null,"tapeDays":null,"tapeText":null}
            decorMonths       | 2026-12    | {"title":"12월의 나","titlePattern":"check"}
            decorSettings     | main       | {"paper":"px_onsen","paperLight":"night","handwriting":false}
            dDays             | main       | {"date":"2027-01-15","name":"강릉 여행","image":null,"sticker":"tree"}
            wakeAlarmDays     | 2026-12-27 | {"skipsWake":true,"skipsNap":false,"skipsAfterNight":false,"usesMission":true}
            myItems           | myAb12Cd34 | {"name":"우리 집 고양이","look":"px","image":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1","madeAt":1798300799000}""",
    )
    fun `보낸 값이 그대로 돌아온다`(collection: String, key: String, value: String) {
        assertThat(push(collection, key, value).rejected).isEmpty()

        assertThat(stored(collection, key)).isEqualTo(objectMapper.readTree(value))
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '`',
        textBlock = """
            decorDays         | 2026-02-30 | {}                                      | decorDays 의 key 가 아닙니다
            decorMonths       | 2026-13    | {}                                      | decorMonths 의 key 가 아닙니다
            decorSettings     | other      | {}                                      | decorSettings 의 key 가 아닙니다
            decorDays         | 2026-12-24 | {"sticker":"그림 이름"}                  | sticker 는 영문·숫자 1~32자여야 합니다
            decorDays         | 2026-12-24 | {"tapePattern":"dot","tapeDays":8}      | tapeDays 는 1~7이어야 합니다
            dDays             | main       | {"name":"날짜가 없는 디데이"}              | date 가 있어야 합니다
            dDays             | main       | {"date":"2027-01-15","image":"../a"}    | 그림의 해시가 아닙니다
            wakeAlarmSettings | main       | {"commuteMinutes":-10}                  | commuteMinutes 는 0~360이어야 합니다
            wakeAlarmSettings | main       | {"eveningWakeMinute":1440}              | eveningWakeMinute 는 0~1439이어야 합니다
            wakeAlarmSettings | main       | {"backupCount":11}                      | backupCount 는 0~10이어야 합니다
            wakeAlarmSettings | main       | {"backupMinutes":0}                     | backupMinutes 는 1~60이어야 합니다
            myItems           | tree       | {}                                      | myItems 의 key 가 아닙니다
            myItems           | myAb12Cd34 | {"image":"cat.webp"}                    | 그림의 해시가 아닙니다""",
    )
    fun `받을 수 없는 값은 이유와 함께 돌려준다`(collection: String, key: String, value: String, message: String) {
        assertThat(push(collection, key, value).rejected.single().message).isEqualTo(message)
    }

    @ParameterizedTest
    @CsvSource("60, 35", "0, 360")
    fun `알람 설정은 바꾼 칸만 보내도 나머지가 처음 값으로 채워진다`(prepareMinutes: Int, commuteMinutes: Int) {
        push("wakeAlarmSettings", "main", """{"prepareMinutes":$prepareMinutes,"commuteMinutes":$commuteMinutes,"mission":"walk"}""")

        val settings = stored("wakeAlarmSettings", "main")
        assertThat(settings["prepareMinutes"].intValue()).isEqualTo(prepareMinutes)
        assertThat(settings["commuteMinutes"].intValue()).isEqualTo(commuteMinutes)
        assertThat(settings["mission"].textValue()).isEqualTo("walk")
        assertThat(settings["afterNightMinutes"].intValue()).isEqualTo(420)
        assertThat(settings["napOn"].booleanValue()).isTrue()
        assertThat(settings["backupCount"].intValue()).isEqualTo(2)
        assertThat(settings["ringsOnTablet"].booleanValue()).isFalse()
    }

    private fun push(collection: String, key: String, value: String): SyncResponse {
        val now = System.currentTimeMillis()
        val change = SyncChangeRequest(key, changedAt = now, value = objectMapper.readTree(value))
        return syncLedger.exchange(userId, deviceId = 1, SyncRequest(sentAt = now, changes = mapOf(collection to listOf(change))))
    }

    /** 다른 기기가 받는 JSON */
    private fun stored(collection: String, key: String): JsonNode {
        entityManager.flush()
        entityManager.clear()
        val change = syncLedger.pull(userId, null).changes.getValue(collection).single { it.key == key }
        return objectMapper.valueToTree(change.value)
    }
}
