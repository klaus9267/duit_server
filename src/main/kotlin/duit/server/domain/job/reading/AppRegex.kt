package duit.server.domain.job.reading

// 공고 글을 읽는 규칙은 앱(duty-it)의 Dart 코드를 옮긴 것이다. Dart 정규식(JavaScript 문법)과 Java 정규식은 같은 글자라도
// 뜻이 다른 곳이 있어, 앱의 패턴을 그대로 적고 여기서 같은 뜻의 Java 패턴으로 바꾼다.
//   \s      Java 는 ASCII 공백만 본다. 공고에는 줄바꿈 없는 공백(NBSP)·전각 공백이 흔하다
//   $       Java 는 끝에 붙은 줄바꿈 앞에서도 맞는다
//   ^ $ .   여러 줄 모드와 점이 보는 줄바꿈 문자가 다르다
// Java 는 뒤돌아보기 안에 길이가 정해지지 않은 반복을 쓸 수 없다. 짧게 제한해 적거나(\s{0,9}) 코드로 확인한다
// Java 는 묶음의 반복 (…)+ 를 재귀로 돌아 글이 길면 스택이 넘친다. 되돌아가지 않아도 결과가 같은 반복은 (…)++ 로 적는다

/** JavaScript 의 `\s` 에 드는 문자 */
internal const val BLANKS =
    "\\t\\n\\x0B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

/** 줄바꿈(\n)을 뺀 공백 */
internal const val BLANKS_IN_LINE =
    "\\t\\x0B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

private const val LINE_ENDS = "\\n\\r\\u2028\\u2029"

/** 앱의 정규식 [pattern] 과 같은 뜻의 [Regex] */
internal fun appRegex(
    pattern: String,
    ignoreCase: Boolean = false,
    multiLine: Boolean = false,
    dotAll: Boolean = false,
): Regex {
    val converted = StringBuilder()
    var inClass = false
    var index = 0
    while (index < pattern.length) {
        val char = pattern[index]
        when {
            char == '\\' -> {
                index++
                converted.append(
                    when (val escaped = pattern[index]) {
                        's' -> if (inClass) BLANKS else "[$BLANKS]"
                        'S' -> "[^$BLANKS]".also { require(!inClass) { "문자 묶음 안의 \\S 는 옮기지 않았다: $pattern" } }
                        'b', 'B', 'w', 'W' -> throw IllegalArgumentException("\\$escaped 는 뜻이 달라 쓰지 않는다: $pattern")
                        else -> "\\$escaped"
                    }
                )
            }
            inClass -> {
                if (char == ']') inClass = false
                // Java 는 문자 묶음 안의 [ 와 && 를 따로 읽는다
                converted.append(if (char == '[' || char == '&') "\\$char" else char)
            }
            char == '[' -> {
                inClass = true
                converted.append(char)
                if (pattern.getOrNull(index + 1) == '^') converted.append(pattern[++index])
            }
            char == '.' -> converted.append(if (dotAll) "(?s:.)" else "[^$LINE_ENDS]")
            char == '^' && multiLine -> converted.append("(?:^|(?<=[$LINE_ENDS]))")
            char == '$' -> converted.append(if (multiLine) "(?=[$LINE_ENDS]|\\z)" else "\\z")
            else -> converted.append(char)
        }
        index++
    }
    return if (ignoreCase) Regex(converted.toString(), RegexOption.IGNORE_CASE) else Regex(converted.toString())
}

internal fun appWords(pattern: String): Regex = appRegex(pattern, ignoreCase = true)

private val blankChars: Set<Char> =
    (listOf('\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u0085', '\u00A0', '\u1680', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF') +
        ('\u2000'..'\u200A')).toSet()

/** Dart 의 `trim()` */
internal fun String.appTrim(): String = trim { it in blankChars }

internal fun Regex.found(text: String): Boolean = containsMatchIn(text)

/** 맞은 자리의 [index] 번째 묶음. 맞지 않은 묶음은 null */
internal fun MatchResult.group(index: Int): String? = groups[index]?.value

internal val MatchResult.start: Int get() = range.first
internal val MatchResult.end: Int get() = range.last + 1

/** [accepts] 가 맞다고 한 자리에서 시작하는 것만 찾는다. 길이 제한 없는 뒤돌아보기 대신 쓴다 */
internal fun Regex.findAllFrom(text: String, accepts: (start: Int) -> Boolean): Sequence<MatchResult> = sequence {
    var from = 0
    while (from <= text.length) {
        val match = find(text, from) ?: break
        if (accepts(match.start)) {
            yield(match)
            from = if (match.end == match.start) match.end + 1 else match.end
        } else {
            from = match.start + 1
        }
    }
}

/** [index] 가 있는 줄에서 [index] 앞까지 */
internal fun String.lineBefore(index: Int): String =
    if (index == 0) "" else substring(lastIndexOf('\n', index - 1) + 1, index)

/** [match] 가 시작한 줄부터 끝난 줄까지 */
internal fun String.linesOf(match: MatchResult): String {
    val start = if (match.start == 0) 0 else lastIndexOf('\n', match.start - 1) + 1
    val end = indexOf('\n', match.end)
    return substring(start, if (end < 0) length else end)
}
