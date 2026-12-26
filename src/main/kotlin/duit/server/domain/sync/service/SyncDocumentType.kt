package duit.server.domain.sync.service

import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncValue

/**
 * [SyncDocument] 로 두는 종류 하나. 기능마다 빈으로 등록한다.
 * 저장한 JSON 을 [valueType] 으로 다시 읽으므로, 칸을 더할 때는 기본값을 주고 있던 칸의 타입은 바꾸지 않는다
 */
class SyncDocumentType<V : SyncValue>(
    val collection: String,
    val valueType: Class<V>,
    private val isKey: (String) -> Boolean,
) {
    init {
        require(collection.length <= SyncDocument.COLLECTION_LENGTH)
    }

    fun requireValidKey(key: String) =
        require(key.length <= SyncDocument.KEY_LENGTH && isKey(key)) { "$collection 의 key 가 아닙니다" }
}
