package duit.server.domain.sync.service

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncDocumentId
import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.repository.SyncDocumentRepository
import duit.server.domain.user.entity.User
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component

@Component
class SyncDocumentStore(
    types: List<SyncDocumentType<*>>,
    private val syncDocumentRepository: SyncDocumentRepository,
    private val objectMapper: ObjectMapper,
) : SyncStore<SyncValue, SyncDocument> {

    private val types: Map<String, SyncDocumentType<*>> = types.associateBy { it.collection }

    override val collections: Set<String>
        get() = types.keys

    override fun valueType(collection: String): Class<out SyncValue> = types.getValue(collection).valueType

    override fun requireValidKey(collection: String, key: String) = types.getValue(collection).requireValidKey(key)

    // 키 하나하나를 IN 으로 묻지 않고 처음과 끝 사이를 읽는다. 바뀐 것은 대개 이웃한 날이고, 개수마다 다른 SQL 이 생기지 않는다
    override fun find(userId: Long, collection: String, keys: Collection<String>): List<SyncDocument> =
        syncDocumentRepository.findAllByKeyRange(userId, collection, keys.min(), keys.max())

    override fun findChanged(userId: Long, after: Long, upTo: Long, limit: Limit): List<SyncDocument> =
        syncDocumentRepository.findChanged(userId, after, upTo, limit)

    override fun create(user: User, collection: String, key: String): SyncDocument =
        syncDocumentRepository.save(SyncDocument(SyncDocumentId(user.id!!, collection, key), user))

    override fun read(row: SyncDocument): SyncValue = objectMapper.readValue(row.body, valueType(row.collection))

    override fun write(row: SyncDocument, value: SyncValue?) {
        row.body = value?.let(objectMapper::writeValueAsString) ?: SyncDocument.EMPTY_BODY
    }
}
