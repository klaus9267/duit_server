package duit.server.domain.assistant.guard

import java.text.Normalizer

/** 글자에 덧붙인 기호(취소선·억양 등)와 보이지 않는 글자 */
private val ATTACHED = Regex("[\\p{Mn}\\p{Me}\\p{Cf}]")

/** 모양만 바꾼 글을 견줄 수 있게 고른다: 전각·장식 글자는 보통 글자로, 덧붙인 기호와 보이지 않는 글자는 빼고, 소문자로 */
internal fun plainText(text: String): String =
    Normalizer.normalize(Normalizer.normalize(text, Normalizer.Form.NFKD).replace(ATTACHED, ""), Normalizer.Form.NFC).lowercase()

/** [plain] 에서 [keep] 인 글자만(보통은 글자와 숫자) 남긴 글. 띄어 쓰거나 기호를 끼워 쓴 말도 한 낱말로 보인다 */
internal class LetterView(plain: String, keep: (Char) -> Boolean = Char::isLetterOrDigit) {
    private val positions = IntArray(plain.length)

    val text: String = buildString(plain.length) {
        plain.forEachIndexed { index, char ->
            if (keep(char)) {
                positions[length] = index
                append(char)
            }
        }
    }

    /** [text] 의 [range] 가 원래 글에서 차지하는 자리 */
    fun positionsOf(range: IntRange): IntRange = positions[range.first]..positions[range.last]
}
