package duit.server.domain.sync.service

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.image.repository.PrivateImageRepository
import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncDocumentId
import duit.server.domain.sync.entity.SyncImageValue
import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.repository.SyncDocumentRepository
import duit.server.domain.user.entity.User
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class SyncDocumentStore(
    types: List<SyncDocumentType<*>>,
    private val syncDocumentRepository: SyncDocumentRepository,
    private val privateImageRepository: PrivateImageRepository,
    private val objectMapper: ObjectMapper,
) : SyncStore<SyncValue, SyncDocument> {

    private val types: Map<String, SyncDocumentType<*>> = types.associateBy { it.collection }

    override val collections: Set<String>
        get() = types.keys

    /** 그림을 곁들이는 종류 */
    val imageCollections: Set<String> =
        types.filter { SyncImageValue::class.java.isAssignableFrom(it.valueType) }.mapTo(HashSet()) { it.collection }

    override fun valueType(collection: String): Class<out SyncValue> = types.getValue(collection).valueType

    override fun requireValidKey(collection: String, key: String) = types.getValue(collection).requireValidKey(key)

    // 키 하나하나를 IN 으로 묻지 않고 처음과 끝 사이를 읽는다. 바뀐 것은 대개 이웃한 날이고, 개수마다 다른 SQL 이 생기지 않는다
    override fun find(userId: Long, collection: String, keys: Collection<String>): List<SyncDocument> =
        syncDocumentRepository.findAllByKeyRange(userId, collection, keys.min(), keys.max())

    override fun findChanged(userId: Long, after: Long, upTo: Long, limit: Limit): List<SyncDocument> =
        syncDocumentRepository.findChanged(userId, after, upTo, limit)

    override fun requireRoom(userId: Long, collection: String) {
        val max = types.getValue(collection).maxCount?.invoke(userId) ?: return
        if (syncDocumentRepository.countLive(userId, collection) >= max) throw SyncFullException("${max}개까지 둘 수 있습니다")
    }

    override fun create(user: User, collection: String, key: String): SyncDocument {
        val id = SyncDocumentId(user.id!!, collection, key)
        if (types.getValue(collection).maxCount != null && syncDocumentRepository.countAll(id.userId, collection) >= MAX_ROWS) {
            throw SyncFullException("더 만들 수 없습니다")
        }
        return syncDocumentRepository.save(SyncDocument(id, user))
    }

    override fun read(row: SyncDocument): SyncValue = objectMapper.readValue(row.body, valueType(row.collection))

    override fun write(row: SyncDocument, value: SyncValue?) {
        row.body = value?.let(objectMapper::writeValueAsString) ?: SyncDocument.EMPTY_BODY
        changeImage(row, (value as? SyncImageValue)?.image)
    }

    private fun changeImage(row: SyncDocument, image: String?) {
        if (image == row.imageHash) return
        privateImageRepository.touch(row.getId().userId, listOfNotNull(row.imageHash, image), LocalDateTime.now())
        row.imageHash = image
    }

    companion object {
        /** 키를 앱이 마음대로 정하는 종류에서 한 사람이 만드는 줄 수. 지운 줄도 다른 기기에 알려야 해서 남으므로, 만들고 지우기를 되풀이해도 끝없이 늘지 않게 한다 */
        const val MAX_ROWS = 3_000
    }
}
