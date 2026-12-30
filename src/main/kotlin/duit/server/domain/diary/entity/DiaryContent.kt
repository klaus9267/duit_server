package duit.server.domain.diary.entity

/** 일지 한 장에 담는 것. [body] 가 null 이면 지운 장이고, 지운 장에는 사진도 남기지 않는다 */
class DiaryContent(val body: ByteArray?, photoHash: String?) {
    val photoHash: String? = photoHash.takeIf { body != null }

    init {
        body?.let {
            require(it.size <= MAX_BODY_BYTES) { "한 장은 ${MAX_BODY_BYTES / 1024}KB까지 쓸 수 있습니다" }
            DiaryEnvelope.requireLocked(it)
        }
        photoHash?.let(DiaryPhoto::requireValidHash)
    }

    companion object {
        /** 잠근 뒤의 크기 */
        const val MAX_BODY_BYTES = 64 * 1024
    }
}
