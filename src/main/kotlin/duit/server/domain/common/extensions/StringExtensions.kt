package duit.server.domain.common.extensions

/** 글을 [max] 자 안으로 줄인다. 줄이면 끝에 … 를 붙인다. 두 글자로 된 그림 문자(서로게이트 쌍)는 가운데를 자르지 않는다 */
fun String.ellipsize(max: Int): String {
    if (length <= max) return this
    val end = if (this[max - 2].isHighSurrogate()) max - 2 else max - 1
    return substring(0, end).trimEnd() + "…"
}
