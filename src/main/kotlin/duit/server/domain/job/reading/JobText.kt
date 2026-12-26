package duit.server.domain.job.reading

/** 병원이 공고의 자유 입력 칸에 적은 글을 다듬는다. 앱의 `job_text.dart` 와 같은 규칙이다 */
internal object JobText {

    private const val QUOTED = 60

    private val bracketed = appRegex("""^\([^)]*\)$""")
    private val leavingAndComing = appRegex("""출\s*,\s*퇴근""")
    private val otherBox = appRegex("""^(.*?)[,\s]*\(?기타\s*[:(](.*?)\)?\s*$""", dotAll = true)
    private val blanks = appRegex("""\s+""")
    private val trailing = appRegex("""[\s,.;*★]+$""")
    private val clause = appRegex("""[*※■▶★●○□◆;]|[.,]\s|\s[-/]\s|\s{2,}|[-=_~]{2,}""")
    private val koreanNumber = appRegex("""^[가-하][.)]\s+""")
    private val bullet =
        appRegex("""^(?:[-–•·∙ㆍ‧・*○◦●□ㅁ■▪※★☆◆◇▶▷>ㅇ❍]+\s*|[Oo]\s+|\(?\d{1,2}[.)](?!\d)\s*)++""")
    private val nothing =
        appRegex("""^(?:[\s.,()/~*–-]*|등|없음|무관|해당\s*(?:사항\s*)?없음|그\s*외\s*없음)$""")

    /** `간호사 면허증, 자격증 사본(해당자, 1부)` 같은 목록을 괄호 밖에서만 나눈다 */
    fun items(text: String, separators: String = ",;\n"): List<String> {
        val items = mutableListOf<String>()
        val item = StringBuilder()
        var depth = 0
        fun end() {
            val cleaned = clean(item.toString())
            // "요양보호사 자격증⏎(채용 시 제출)" 은 두 줄에 적은 하나다
            if (items.isNotEmpty() && bracketed.found(cleaned)) {
                items[items.lastIndex] = items.last() + cleaned
            } else if (cleaned.isNotEmpty()) {
                items += cleaned
            }
            item.clear()
        }

        for (char in text.replace('\r', '\n').replace(leavingAndComing, "출퇴근")) {
            if (char == '(' || char == '[') depth++
            if (char == ')' || char == ']') depth = if (depth == 0) 0 else depth - 1
            // 닫지 않은 괄호는 그 줄에서 끝난다
            if (char == '\n') depth = 0
            if (depth == 0 && char in separators) end() else item.append(char)
        }
        end()
        return items
    }

    /** 고용24 의 `이력서,기타(자격증 사본)` 을 체크한 칸과 직접 적은 글로 나눈다 */
    fun other(text: String): Pair<String, String> =
        otherBox.find(text)?.let { it.group(1).orEmpty() to it.group(2).orEmpty() } ?: (text to "")

    /** 글머리표를 뗀 한 줄. 아무 뜻이 없으면 빈 글 */
    fun clean(text: String): String {
        val line = text.replace(blanks, " ").appTrim()
            .replaceFirst(bullet, "")
            .replaceFirst(trailing, "")
            .appTrim()
        return if (nothing.found(line)) "" else line
    }

    /** [match] 가 있는 줄, 긴 줄이면 그 절만 짧게 잘라 옮긴다 */
    fun quote(text: String, match: MatchResult): String {
        val line = text.linesOf(match)
        if (line.length <= QUOTED) return plain(line)

        val at = match.start - (if (match.start == 0) 0 else text.lastIndexOf('\n', match.start - 1) + 1)
        val before = line.substring(0, at).split(clause).last().codePoints().toArray().toList()
        val after = line.substring(at).split(clause).first().codePoints().toArray().toList()
        val lead = before.drop(maxOf(0, before.size - QUOTED / 2))
        val said = plain((lead + after.take(QUOTED - lead.size)).joinToString("") { String(Character.toChars(it)) })
        return buildString {
            if (lead.size < before.size) append('…')
            append(said)
            if (!clean(line).endsWith(said)) append('…')
        }
    }

    private fun plain(line: String): String = clean(line).replaceFirst(koreanNumber, "")

    /** 공공기관이 쓰는 긴 글이면 목록으로 읽지 않는다 */
    fun isProse(text: String): Boolean {
        val lines = text.replace('\r', '\n').split('\n').filter { it.appTrim().isNotEmpty() }
        return lines.size > 1 && text.length > 160 || lines.size > 8
    }

    private val entity = Regex("&(?:#(\\d+)|#[xX]([0-9a-fA-F]+)|([a-zA-Z]+));")
    private val named = mapOf("amp" to "&", "apos" to "'", "gt" to ">", "lt" to "<", "nbsp" to " ", "quot" to "\"")

    /** 글에 남은 `&amp;`, `&#40;` 같은 표기를 글자로 바꾼다 */
    fun decode(text: String): String =
        if ('&' !in text) {
            text
        } else {
            entity.replace(text) { match ->
                val code = match.group(1)?.toIntOrNull() ?: match.group(2)?.toIntOrNull(16)
                when {
                    code != null -> if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else match.value
                    else -> match.group(3)?.let { named[it] ?: named[it.lowercase()] } ?: match.value
                }
            }
        }
}
