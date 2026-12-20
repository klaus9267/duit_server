package duit.server.infrastructure.external.llm

/** 채팅 모델 호출. 응답은 항상 스트림으로 받아 [ChatStreamListener] 에 흘리고, 다 받으면 돌려준다 */
interface LlmClient {
    val isConfigured: Boolean

    /** @throws LlmException */
    fun complete(
        request: ChatRequest,
        listener: ChatStreamListener = ChatStreamListener.NONE,
        cancellation: LlmCancellation = LlmCancellation.NONE,
    ): ChatCompletion
}
