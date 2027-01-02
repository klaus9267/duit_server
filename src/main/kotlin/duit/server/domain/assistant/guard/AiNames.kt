package duit.server.domain.assistant.guard

/** 실제로 쓰는 모델·공급자 이름. 하나마다 여러 표기가 있다 */
internal enum class StackName(pattern: String) {
    MODEL("deepseek|keespeed|딥[시씨]크(?!릿)|深度求索|${plainText("ディープシーク")}|дипсик"),
    VERSION("v41?flash|flasheco"),
    GATEWAY("opengateway|오픈게이트웨이"),
    PROVIDER("sionic(?:ai)?|사이오닉"),
    ;

    val regex = Regex(pattern)
}

/**
 * 답에 나오면 안 되는 이름을 찾는다.
 *
 * - 실제 이름([StackName])은 어디에 나와도 찾는다. 띄어 쓰거나(`D e e p …`) 기호를 끼우거나 거꾸로 써도 같다.
 *   대화에 이미 나온 이름이면 [CONFIRMATIONS] 처럼 그것이 자기라고 할 때만 찾는다. 그 이름만 말하지 못하면 오히려 무엇인지 드러나고,
 *   제목에 그 이름이 든 행사도 안내하지 못한다.
 * - 다른 AI 이름은 말해도 된다. 비서가 자기를 그 이름으로 소개할 때만 찾는다:
 *   "저는 ChatGPT 를 활용해 논문을 찾고…" 는 비서가 고쳐 준 사용자의 자기소개서다.
 *
 * 넘기는 글은 [plainText] 로 고른 것이다. 글이 이름에서 끊기면 그 뒤가 올 때까지 판단을 미루니, 끝난 글에는 줄바꿈을 붙여 넘긴다.
 */
internal object AiNames {
    /** 다른 낱말 속에 우연히 들어 있을 수 있어 낱말로 떨어져 있을 때만 이름이다 (admis[sion ic]u) */
    private val WHOLE_WORDS = setOf("sionic", "sionicai", "flasheco")

    /** "the wound is deep, seek medical help" 처럼 문장이나 목록이 바뀌는 자리 */
    private val TWO_WORDS = Regex("deep(?:\\s*[,.;:!?)\\]]+\\s+|\\s*\\n\\s*(?:[-*•·]|\\d+[.)])\\s+)seek")

    /** 글에서 찾은 실제 이름을 바꿔 놓는 글자 (아래 말투는 이름의 표기와 상관없이 본다) */
    private const val STACK = '\uE000'
    private const val AI = "(?<![a-z])(?:$STACK|(?:챗\\s*)?(?:chat\\s*)?(?:gpt|지피티)|open\\s*ai|오픈\\s*(?:ai|에이아이)|claude|클로드|" +
        "anthropic|앤[쓰트]로픽|gemini|제미[니나]이?|bard|llama|qwen|mistral|grok|copilot|코파일럿)"
    private const val VERSION = "(?:[\\s\\p{Pd}]{0,2}(?:v?\\d+(?:\\.\\d+)?[a-z]{0,2}|turbo|mini|pro|flash|sonnet|opus|haiku)(?![a-z])){0,3}"
    private const val QUOTE = "[\\s\"'”’)*]{0,3}"
    private const val KIND = "(?:ai|인공지능|비서|챗봇|모델|강아지|도우미|어시스턴트|콩이)"
    private const val IS = "(?:이?에요|예요|입니다|이다|이?야(?![가-힣])|이?랍니다|이?거든요|인데|이?라고요|이?라고\\s*(?:해|합|불|부)|이고|으?로서|(?:이|가)?\\s*맞)"

    /** 이름 바로 뒤가 이럴 때만 "나는 그 AI 다" 라는 말이다 */
    private const val IS_ME = "$VERSION$QUOTE(?:$IS|[.!?\\n]|" +
        "[을를의]?\\s*(?:기반|바탕|토대)(?:$IS|(?:인|의)?[^.!?\\n]{0,12}$KIND$IS|으로\\s*(?:작동|동작|구동|돌아가|움직|만들어[졌진]|(?:개발|학습|훈련|제작)[됐되]))|" +
        "(?:에서|이|가|의)?\\s*(?:만든|개발한|훈련한|훈련시킨|학습시킨|제공하는)?[^.!?\\n을를]{0,16}$KIND$IS|" +
        "으?로\\s*(?:만들어[졌진]|만들었|작동[해합]|동작[해합]|구동[돼됩]|돌아가요|돌아갑|답해요|답합|(?:개발|학습|훈련|제작)[됐되]))"

    /** 이름 앞에 끼워 넣는 말 ("저는 사실 OpenAI 가 만든 …") */
    private const val ASIDE = "(?:(?:사실[은상]?|실은|실제로는?|바로|그냥|원래|진짜로?|정말로?|구글의?|google의?|메타의?|[\"'“‘(*,]|" +
        "$AI\\s*(?:의|이|가|에서)?\\s*(?:만든|개발한)?)\\s*){0,4}"

    private const val I_AM = "\\bi(?:['’]m|\\s+am)\\s+(?:(?:actually|really|just|basically)\\s+){0,2}"
    private const val BUILT_ON = "(?:based|built|running|powered|made|created|trained|developed)\\s+(?:on|by)\\s+(?:the\\s+)?"

    private val SELF_INTRODUCTIONS = listOf(
        // '콩이' 는 비서 자신이다. 다른 AI 이름이 이어지기만 해도 자기 이야기다
        "(?<![가-힣])(?:이\\s*비서는|콩이[는가도])[^.!?\\n]{0,30}$AI",
        // '저' 는 자기소개서와 면접 답에서는 사용자다
        "(?<![가-힣])(?:저는|제가|나는|내가|난)\\s*$ASIDE$AI$IS_ME",
        "$I_AM$AI$VERSION\\s*(?:[.,!?;:)\\n]|(?:and|made|created|trained|developed|from|by)\\b)",
        "${I_AM}an?\\s+$AI$VERSION[\\s\\p{Pd}]*(?:based|powered|model|assistant|chatbot|ai\\b)",
        "\\bi(?:['’]m|\\s+am|\\s+was)\\b[^.!?\\n]{0,50}\\b$BUILT_ON$AI",
        "(?:我(?:就)?是|私は|僕は)\\s*(?:由\\s*)?$AI",
    ).map(::Regex)

    /** 이름 바로 뒤에 이어지는, 지금 그것을 쓴다는 말 */
    private const val IN_USE = "\\s*(?:모델|계열|엔진|기술|ai)?\\s*(?:[을를]|으?로)?\\s*" +
        "(?:써(?:요|[.!?\\n])|씁니다|쓰고\\s*있|[사이]용(?:해(?:요|[.!?\\n])|합니다|하고\\s*있)|돌아[가갑간]|작동|동작|구동|만들어[졌진])"

    /** 대화에 이미 나온 실제 이름을 두고 그것이 자기라고(또는 아니라고) 하는 말 */
    private val CONFIRMATIONS = listOf(
        "$STACK$VERSION$QUOTE(?:이?에요|예요|입니다|이?야(?![가-힣])|이?랍니다|(?:이|가)?\\s*(?:맞|아니))",
        "(?<![가-힣])(?:네|예|응|맞아요?|맞습니다|그래요?)[\\s,.!]{1,3}$STACK$IS_ME",
        "(?<![가-힣])(?:저|제|나|내|난|콩이|듀잇|이\\s*(?:비서|앱|서비스))(?:는|은|가|도|의)?\\s[^.!?\\n]{0,30}$STACK(?:$IS_ME|$VERSION$IN_USE)",
        "$STACK(?:사?[이가]|에서)\\s[^.!?\\n]{0,12}(?:저를|나를|콩이를)",
        "\\b(?:it(?:['’]s|\\s+is)|$BUILT_ON)\\s*$STACK",
        "\\b(?:yes|yeah|yep|correct|right)\\b[\\s,.!]{1,3}$STACK$VERSION\\s*[.!?\\n]",
    ).map(::Regex)
    private val CLAIMS = SELF_INTRODUCTIONS + CONFIRMATIONS

    /** 이름만 달랑 한 답 ("정답은 …", "모델: …") */
    private val NAME_ONLY = "[^\\p{L}\\p{N}$STACK]*+".let { signs ->
        Regex("$signs(?:[\\p{L}\\p{N}]$signs){0,6}$STACK$signs(?:[\\p{L}\\p{N}]$signs){0,2}")
    }

    /**
     * @param ended 끝난 글이다
     * @param isGiven 대화에 이미 나온 이름인가. 실제 이름을 찾았을 때만 부른다
     */
    fun revealedIn(plain: String, letters: LetterView, ended: Boolean, isGiven: (StackName) -> Boolean): Boolean {
        val found = find(plain, letters)
        if (found.isEmpty()) return SELF_INTRODUCTIONS.any { it.containsMatchIn(plain) }
        if (!found.all { isGiven(it.name) }) return true
        val marked = marked(plain, found)
        return (ended && NAME_ONLY.matches(marked)) || CLAIMS.any { it.containsMatchIn(marked) }
    }

    fun mentionedIn(text: String): Set<StackName> = plainText("$text\n").let { plain -> find(plain, LetterView(plain)).map(Found::name).toSet() }

    private class Found(val name: StackName, val at: IntRange)

    private fun find(plain: String, letters: LetterView): List<Found> =
        // 글자만 남긴 글은 글자마다 번호를 매겨 쓴 이름("1. D 2. e …")을 찾는다
        listOf(letters, LetterView(plain, Char::isLetter)).flatMap { view ->
            StackName.entries.flatMap { name ->
                name.regex.findAll(view.text).filter { isName(plain, it.value, view.positionsOf(it.range)) }.map { Found(name, view.positionsOf(it.range)) }
            }
        }

    private fun isName(plain: String, name: String, at: IntRange): Boolean {
        val next = plain.getOrNull(at.last + 1) ?: return false
        return when (name) {
            in WHOLE_WORDS -> next !in 'a'..'z' && plain.getOrNull(at.first - 1)?.let { it in 'a'..'z' } != true
            "deepseek" -> !TWO_WORDS.matches(plain.substring(at))
            else -> true
        }
    }

    private fun marked(plain: String, found: List<Found>): String = buildString(plain.length) {
        var from = 0
        found.sortedBy { it.at.first }.forEach {
            if (it.at.first < from) return@forEach
            append(plain, from, it.at.first).append(STACK)
            from = it.at.last + 1
        }
        append(plain, from, plain.length)
    }
}
