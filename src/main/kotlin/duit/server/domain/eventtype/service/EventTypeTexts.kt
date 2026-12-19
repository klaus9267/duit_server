package duit.server.domain.eventtype.service

import duit.server.domain.eventtype.entity.EventType
import java.text.Normalizer
import java.util.Locale

/**
 * 관리자가 입력한 유형 이름·설명을 저장할 꼴로 다듬고, 이름이 겹치는지 따진다.
 *
 * - 이름: 호환 문자를 펴고(NFKC: 전각 영문·숫자 → 반각, 겹낱자로 쓴 한글 → 완성형), 보이지 않는 문자(폭 없는 공백 등)를 빼고,
 *   공백을 한 칸으로 줄인다. 앱·웹 화면에 그대로 나가는 짧은 이름이라 보이는 대로 저장한다
 * - 설명: 글자는 그대로 두고(NFC) 보이지 않는 문자를 빼고 공백을 한 칸으로 줄인다
 * - 겹침: 공백·대소문자·악센트를 무시한다. "세미나 실습" 과 "세미나실습" 은 같은 이름이다.
 *   DB 의 이름 유니크 키(utf8mb4_0900_ai_ci, 대소문자·악센트 무시)보다 넓게 잡아 DB 에서 막히기 전에 알아듣는 말로 거절한다
 */
internal object EventTypeTexts {

    private val INVISIBLE = Regex("\\p{Cf}")
    private val WHITESPACE = Regex("\\s+")
    private val COMBINING_MARK = Regex("\\p{M}")

    fun name(raw: String): String {
        val name = clean(Normalizer.normalize(raw, Normalizer.Form.NFKC))
        require(name.isNotEmpty()) { "유형 이름은 비워 둘 수 없습니다" }
        require(name.length <= EventType.NAME_LENGTH) { "유형 이름은 ${EventType.NAME_LENGTH}자까지입니다" }
        return name
    }

    fun description(raw: String): String {
        val description = clean(Normalizer.normalize(raw, Normalizer.Form.NFC))
        require(description.isNotEmpty()) { "유형 설명은 비워 둘 수 없습니다" }
        require(description.length <= EventType.DESCRIPTION_LENGTH) { "유형 설명은 ${EventType.DESCRIPTION_LENGTH}자까지입니다" }
        return description
    }

    /** 이름이 겹치는지 따질 때 쓰는 값 */
    fun nameKey(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKD)
            .replace(COMBINING_MARK, "")
            .replace(INVISIBLE, "")
            .replace(WHITESPACE, "")
            .lowercase(Locale.ROOT)

    private fun clean(value: String): String = value.replace(INVISIBLE, "").replace(WHITESPACE, " ").trim()
}
