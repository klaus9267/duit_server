package duit.server.domain.job.reading

internal enum class CareerKind { ANYONE, NEWCOMERS, EXPERIENCED, BOTH }

/** 공고가 경력으로 받는 사람. [length] 는 요구하는 최소 기간의 글(`3년`, `1년 6개월`) */
internal data class CareerTerms(
    val kind: CareerKind,
    val length: String? = null,
    /** 경력이 있으면 좋지만 없어도 된다 ("우대") */
    val isPreferred: Boolean = false,
) {
    val takesNewcomers: Boolean get() = kind != CareerKind.EXPERIENCED || isPreferred

    companion object {
        private val anyone = appRegex("""(?:경력\s*)?무관|관계\s*없음""")
        private val lengthOfTime = appRegex("""(?<!\d)(?:(\d{1,2})\s*년(?!제))?\s*(?:(\d{1,2})\s*개월)?""")

        fun parse(raw: String): CareerTerms? {
            val rest = raw.replace(anyone, "")
            // "경력, 무관" 은 둘 다 뽑는다
            if (rest != raw) return CareerTerms(if ("경력" in rest) CareerKind.BOTH else CareerKind.ANYONE)
            val isNew = "신입" in raw
            if ("경력" !in raw) return if (isNew) CareerTerms(CareerKind.NEWCOMERS) else null
            if (isNew) return CareerTerms(CareerKind.BOTH)
            return CareerTerms(CareerKind.EXPERIENCED, length = lengthIn(raw), isPreferred = "우대" in raw)
        }

        /** [text] 에 처음 나오는 기간. "분만실 2년 이상 또는 NICU 1년 이상" 처럼 고를 수 있으면 가장 짧은 기간 */
        fun lengthIn(text: String): String? {
            val lengths = lengthOfTime.findAll(text)
                .filter { it.value.appTrim().isNotEmpty() }
                .map { (it.group(1)?.toInt() ?: 0) * 12 + (it.group(2)?.toInt() ?: 0) }
                .toList()
            if (lengths.isEmpty()) return null
            val months = if ("또는" in text) lengths.min() else lengths.first()
            return listOfNotNull(
                "${months / 12}년".takeIf { months >= 12 },
                "${months % 12}개월".takeIf { months % 12 != 0 },
            ).joinToString(" ")
        }
    }
}
