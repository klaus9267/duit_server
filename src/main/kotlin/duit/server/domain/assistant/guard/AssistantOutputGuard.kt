package duit.server.domain.assistant.guard

import duit.server.domain.assistant.prompt.AssistantPrompts
import java.text.Normalizer

/**
 * 모델 답을 화면에 내보내기 전에 검사한다 (모델이 지시를 어겨도 새지 않게 하는 마지막 방어선).
 *
 * - 보안 표식(시스템 프롬프트에만 있는 글)이 나오면 시스템 프롬프트가 새는 것이다.
 * - 비공개 지시문([secretText])을 길게 그대로 옮기면 새는 것이다: 공백·따옴표를 뺀 [SHINGLE] 글자 조각이 [LEAK_SHINGLES] 개 겹치면.
 *   앱 소개처럼 공개해도 되는 부분은 [secretText] 에 넣지 않는다 (정상 답을 막지 않게).
 * - 실제로 쓰는 공급자·모델 이름, 또는 "저는 GPT 기반…" 같은 자기소개가 나오면 막는다.
 *
 * 패턴이 반쯤 나간 채로 끊기지 않게 마지막 [HOLDBACK] 글자는 잡아 두었다가 다음 조각과 함께 검사한다.
 * 한 번 걸리면 그 호출의 나머지 글은 버리고, 이미 보낸 글까지 [REFUSAL] 로 바꾼다 (스트림에 text_replace 를 보낸다).
 */
class AssistantOutputGuard(secretText: String) {
    private val shingles: Set<Int> = normalize(secretText).let { text ->
        if (text.length < SHINGLE) emptySet() else (0..text.length - SHINGLE).map { text.substring(it, it + SHINGLE).hashCode() }.toSet()
    }

    fun stream() = Stream()

    /** 한 번에 받은 글(위젯·기억처럼 사용자에게 보일 도구 인자)을 검사한다 */
    fun violates(text: String): Boolean = stream().run {
        accept(text)
        finish()
        blocked
    }

    /** 모델 호출 한 번의 답을 검사하는 상태 (한 스레드에서만 쓴다) */
    inner class Stream {
        private val released = StringBuilder()
        private val pending = StringBuilder()
        private val scan = StringBuilder()
        private val matched = HashSet<Int>()

        var blocked = false
            private set

        /** @return 지금 내보내도 되는 글 (없으면 빈 문자열) */
        fun accept(delta: String): String {
            if (blocked || delta.isEmpty()) return ""
            pending.append(delta)
            feed(delta)
            if (violates()) return block()
            val releasable = pending.length - HOLDBACK
            if (releasable <= 0) return ""
            return release(releasable)
        }

        /** 답이 끝났다: 잡아 둔 글을 마저 검사하고 내보낸다 */
        fun finish(): String {
            if (blocked) return ""
            if (violates()) return block()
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

        private fun feed(delta: String) {
            scan.append(normalize(delta))
            while (scan.length >= SHINGLE) {
                val hash = scan.substring(0, SHINGLE).hashCode()
                if (hash in shingles) matched.add(hash)
                scan.deleteCharAt(0)
            }
        }

        private fun violates(): Boolean {
            val window = released.takeLast(HOLDBACK).toString() + pending
            return window.contains(AssistantPrompts.CANARY, ignoreCase = true) ||
                STACK_NAMES.containsMatchIn(window) ||
                SELF_IDENTIFICATION.containsMatchIn(window) ||
                matched.size >= LEAK_SHINGLES
        }
    }

    companion object {
        const val REFUSAL = "그건 알려 드릴 수 없어요. 듀잇에서 찾고 싶은 공고나 행사, 공부하고 싶은 내용이 있으면 말씀해 주세요."
        private const val HOLDBACK = 48
        private const val SHINGLE = 20
        private const val LEAK_SHINGLES = 24

        /** 실제로 쓰는 공급자·모델 이름 */
        private val STACK_NAMES = Regex(
            "deep\\s*-?\\s*seek|딥\\s*[시씨]크|open\\s*-?\\s*gateway|오픈\\s*게이트웨이|sionic|사이오닉|flash-eco",
            RegexOption.IGNORE_CASE,
        )

        /** "저는 GPT 기반이에요", "콩이는 GPT 기반이에요" 같은 자기소개 (앞 글자가 한글이면 '지난' 같은 다른 낱말이라 보지 않는다) */
        private val SELF_IDENTIFICATION = Regex(
            "(?<![가-힣])(저는|제가|나는|난|이\\s*비서는|콩이는|콩이가|콩이도)[^.!?\\n]{0,30}(gpt|chat\\s*gpt|openai|claude|anthropic|gemini|bard|llama|qwen|mistral|grok|클로드|제미[니나]이?|챗\\s*지피티|오픈\\s*ai)",
            RegexOption.IGNORE_CASE,
        )

        private fun normalize(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFC).filterNot { it.isWhitespace() || it == '"' || it == '\\' || it == '`' }.lowercase()
    }
}
