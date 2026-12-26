package duit.server.domain.diary.entity

/**
 * 폰이 잠근 글과 사진의 겉모양: 형식 번호 1바이트, nonce 12바이트, 암호문, tag 16바이트.
 * 서버는 열어 볼 수 없지만, 앱의 실수로 잠그지 않은 글이 올라오면 겉모양으로 알아채고 받지 않는다
 */
object DiaryEnvelope {
    /** 잠그면서 늘어나는 크기 */
    const val OVERHEAD_BYTES = 1 + 12 + 16
    private const val FORMAT: Byte = 1

    fun requireLocked(content: ByteArray) =
        require(content.size >= OVERHEAD_BYTES && content[0] == FORMAT) { "앱에서 잠근 내용이 아닙니다" }
}
