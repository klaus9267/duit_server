package duit.server.infrastructure.external.volunteer

/**
 * 같은 공급자를 연달아 부를 때 사이를 띄운다. 1365 는 동시에 여러 번 부르면 HTTP 429 를 돌려준다 (순차 1초 간격은 괜찮다).
 * 수집은 임대를 잡은 서버 한 곳에서 순서대로 돌아 스레드 하나만 쓴다.
 */
class ExternalCallPacer(private val intervalMillis: Long) {
    private var lastCallAt = 0L

    @Synchronized
    fun await() {
        val wait = lastCallAt + intervalMillis - System.currentTimeMillis()
        if (wait > 0) Thread.sleep(wait)
        lastCallAt = System.currentTimeMillis()
    }
}
