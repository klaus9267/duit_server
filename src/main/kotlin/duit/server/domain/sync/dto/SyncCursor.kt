package duit.server.domain.sync.dto

/** 기기가 어디까지 받았는지. 앱은 뜻을 풀지 않고 받은 그대로 다시 보낸다 */
data class SyncCursor(val epoch: Long, val revision: Long) {

    override fun toString(): String = "${epoch.toString(RADIX)}.$revision"

    companion object {
        private const val RADIX = 36
        private val FORMAT = Regex("^([0-9a-z]{1,12})\\.([0-9]{1,18})$")

        /** 읽을 수 없는 값은 없는 것으로 친다. 그러면 처음부터 다시 맞춘다 */
        fun parseOrNull(text: String?): SyncCursor? {
            val (epoch, revision) = text?.let(FORMAT::matchEntire)?.destructured ?: return null
            return SyncCursor(epoch.toLong(RADIX), revision.toLong())
        }
    }
}
