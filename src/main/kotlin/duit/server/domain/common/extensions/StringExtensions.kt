package duit.server.domain.common.extensions

// 보이지 않는 글자와 글 방향을 바꾸는 문자. 그림 문자를 잇는 ZWJ 는 글자 사이에 있을 때만 남긴다
private val INVISIBLE = Regex("[\\u00AD\\u115F\\u1160\\u180E\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060-\\u206F\\u2800\\u3164\\uFEFF\\uFFA0]")
private val WHITESPACE = Regex("""[\p{Cc}\p{Z}\s]+""")
private const val ZWJ = '\u200D'

/** 글을 [max] 자 안으로 줄인다. 줄이면 끝에 … 를 붙인다. 두 글자로 된 그림 문자(서로게이트 쌍)는 가운데를 자르지 않는다 */
fun String.ellipsize(max: Int): String {
    if (length <= max) return this
    val end = if (this[max - 2].isHighSurrogate()) max - 2 else max - 1
    return substring(0, end).trimEnd() + "…"
}

/** 사람이 적은 이름을 한 줄로 다듬는다. 줄바꿈과 이어진 빈칸은 빈칸 하나로 바꾸고, 보이지 않는 글자는 지운다 */
fun String.tidied(): String = replace(INVISIBLE, "").replace(WHITESPACE, " ").trim(' ', ZWJ)
