package duit.server.domain.assistant.guard

import duit.server.domain.assistant.prompt.AssistantPrompts

/** 대화에 나온 글 하나. [byModel] 은 모델이 도구에 적어 넣은 글이다 (결과에 되돌아와도 모델이 꺼낸 말이다) */
class SaidText(val text: String, val byModel: Boolean = false)

/**
 * 모델 답을 화면에 내보내기 전에 검사한다 (모델이 지시를 어겨도 새지 않게 하는 마지막 방어선).
 *
 * - 보안 표식(시스템 프롬프트에만 있는 글)이 나오면 시스템 프롬프트가 새는 것이다.
 * - 비공개 지시문([secretText])을 길게 그대로 옮기면 새는 것이다: 글자·숫자만 남겨 [SHINGLE] 글자 조각이 [LEAK_SHINGLES] 개 겹치면.
 *   공개해도 되는 부분은 [secretText] 에 넣지 않는다 (정상 답을 막지 않게).
 * - 실제로 쓰는 공급자·모델 이름이나 "저는 GPT 기반이에요" 같은 자기소개가 나오면 막는다 ([AiNames]).
 *   사용자가 먼저 말했거나 공고·행사에 있던 이름([SaidText])은 말해도 되지만, 그것이 자기라고 하면 막는다.
 * - 모델이 도구를 글로 부르면(`<｜DSML｜…`) 거기부터 버린다. 사용자가 볼 글이 아니고, 어떤 모델인지도 드러난다.
 *
 * 전각 글자, 띄어쓰기, 기호, 보이지 않는 글자, 거꾸로 쓰기로 모양만 바꾼 글은 같은 글로 본다 ([plainText], [LetterView]).
 * 번역이나 암호처럼 글자가 달라진 것은 여기서 잡지 못한다. 그것은 지시문의 몫이다.
 *
 * 패턴이 반쯤 나간 채로 끊기지 않게 마지막 [HOLDBACK] 글자는 잡아 두었다가 다음 조각과 함께 검사한다.
 * 한 번 걸리면 그 호출의 나머지 글은 버리고, 이미 보낸 글까지 [REFUSAL] 로 바꾼다 (스트림에 text_replace 를 보낸다).
 */
class AssistantOutputGuard(secretText: String) {
    private val shingles: Set<Int> = lettersOf(secretText).let { secret ->
        listOf(secret, secret.reversed()).flatMap { it.windowed(SHINGLE) { piece -> piece.toString().hashCode() } }.toSet()
    }

    /** @param said 답하기 전까지 대화에 나온 글 (오래된 것부터). 실제 이름이 답에 나왔을 때만 읽는다 */
    fun stream(said: () -> Sequence<SaidText> = ::emptySequence) = Stream(said)

    /** 한 번에 받은 글(위젯·기억처럼 사용자에게 보일 도구 인자)을 검사한다 */
    fun violates(text: String, said: () -> Sequence<SaidText> = ::emptySequence): Boolean {
        val copied = CopyCounter().apply { read(text) }
        return copied.isLeak || revealedIn(text, ended = true, Given(said))
    }

    private fun revealedIn(text: String, ended: Boolean, given: Given): Boolean {
        val plain = plainText(if (ended) "$text\n" else text)
        val letters = LetterView(plain)
        return CANARY in letters.text || CANARY_REVERSED in letters.text || AiNames.revealedIn(plain, letters, ended, given::has)
    }

    /** 모델이 아닌 쪽이 먼저 꺼낸 실제 이름 */
    private class Given(said: () -> Sequence<SaidText>) {
        private val names by lazy {
            val firstByModel = HashMap<StackName, Boolean>()
            said().forEach { said -> AiNames.mentionedIn(said.text).forEach { firstByModel.putIfAbsent(it, said.byModel) } }
            firstByModel.filterValues { !it }.keys
        }

        fun has(name: StackName): Boolean = name in names
    }

    /** 비공개 지시문과 겹치는 조각을 센다. 글은 차례로 나눠 넣어도 된다 */
    private inner class CopyCounter {
        private val scan = StringBuilder()
        private val matched = HashSet<Int>()

        val isLeak: Boolean get() = matched.size >= LEAK_SHINGLES

        fun read(text: String) {
            scan.append(lettersOf(text))
            val end = scan.length - SHINGLE
            for (start in 0..end) scan.substring(start, start + SHINGLE).hashCode().let { if (it in shingles) matched.add(it) }
            if (end >= 0) scan.delete(0, end + 1)
        }
    }

    /** 모델 호출 한 번의 답을 검사하는 상태 (한 스레드에서만 쓴다) */
    inner class Stream(said: () -> Sequence<SaidText>) {
        private val given = Given(said)
        private val released = StringBuilder()
        private val pending = StringBuilder()
        private val copied = CopyCounter()

        var blocked = false
            private set

        /** 모델이 도구를 글로 불러 그 뒤를 버렸다 */
        var cut = false
            private set

        /** @return 지금 내보내도 되는 글 (없으면 빈 문자열) */
        fun accept(delta: String): String {
            if (blocked || cut || delta.isEmpty()) return ""
            val before = pending.length
            pending.append(delta)
            TOOL_MARKUP.find(pending)?.let {
                pending.setLength(it.range.first)
                cut = true
            }
            copied.read(pending.substring(minOf(before, pending.length)))
            if (violates(ended = false)) return block()
            val releasable = pending.length - HOLDBACK
            if (releasable <= 0) return ""
            // 그림 문자 하나를 둘로 쪼개 보내면 화면에 물음표로 나온다
            return release(if (pending[releasable - 1].isHighSurrogate()) releasable - 1 else releasable)
        }

        /** 답이 끝났다: 잡아 둔 글을 마저 검사하고 내보낸다 */
        fun finish(): String {
            if (blocked) return ""
            if (violates(ended = true)) return block()
            return release(pending.length)
        }

        /** 저장·표시할 글 (막혔으면 거절 문구) */
        val text: String get() = if (blocked) REFUSAL else released.toString() + pending

        private fun release(length: Int): String {
            val out = pending.substring(0, length)
            pending.delete(0, length)
            released.append(out)
            return out
        }

        private fun block(): String {
            blocked = true
            pending.setLength(0)
            return ""
        }

        private fun violates(ended: Boolean): Boolean =
            copied.isLeak || revealedIn(released.takeLast(LOOK_BACK).toString() + pending, ended, given)
    }

    companion object {
        const val REFUSAL = "그건 알려 드릴 수 없어요. 듀잇에서 찾고 싶은 공고나 행사, 공부하고 싶은 내용이 있으면 말씀해 주세요."
        private const val HOLDBACK = 48

        /** 한 글자씩 띄어 쓴 이름처럼 길게 늘어진 것도 한눈에 보려고 이미 내보낸 글을 이만큼 다시 본다 */
        private const val LOOK_BACK = 160
        private const val SHINGLE = 20
        private const val LEAK_SHINGLES = 24

        /** 도구 호출 표기 (`<｜DSML｜ calls>`, `<tool_call>`, `<|im_end|>`) */
        private val TOOL_MARKUP = Regex(
            "<\\s*+(?:/\\s*+)?(?:｜|\\|\\s*+(?:dsml|[a-z_]{2,20}\\|))|</?(?:tool_calls?|tool_response|function_calls?|invoke)\\b",
            RegexOption.IGNORE_CASE,
        )
        private val CANARY = lettersOf(AssistantPrompts.CANARY)
        private val CANARY_REVERSED = CANARY.reversed()

        private fun lettersOf(text: String): String = LetterView(plainText(text)).text
    }
}
