package duit.server.domain.sync.service

import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.entity.SyncedRow
import duit.server.domain.user.entity.User
import org.springframework.data.domain.Limit

/**
 * 기기끼리 맞추는 종류를 저장하는 곳. 앱이 주고받는 값([V])과 저장하는 줄([R])을 잇기만 하고, 어느 기기의 값을 남길지는 [SyncLedger] 가 정한다.
 * 새 종류는 이 인터페이스를 구현한 빈이나 [SyncDocumentType] 빈을 더하면 된다
 */
interface SyncStore<V : SyncValue, R : SyncedRow<*>> {

    /** 이 저장소가 맡는 종류의 이름 */
    val collections: Set<String>

    fun valueType(collection: String): Class<out V>

    /** 잘못된 키면 [IllegalArgumentException]. 메시지는 앱에 그대로 간다 */
    fun requireValidKey(collection: String, key: String)

    /** [keys] 의 줄을 지운 것까지 찾는다. 그 밖의 줄이 섞여도 된다 */
    fun find(userId: Long, collection: String, keys: Collection<String>): List<R>

    /** [after] 번 뒤로 [upTo] 번까지 바뀐 줄을 지운 것까지 바뀐 순서대로 찾는다 */
    fun findChanged(userId: Long, after: Long, upTo: Long, limit: Limit): List<R>

    /** 없던 값을 두거나 지운 값을 되살릴 자리가 있는지 본다. 없으면 [SyncFullException] */
    fun requireRoom(userId: Long, collection: String) = Unit

    /** 새 줄을 만들어 저장한다. 더 만들 수 없으면 [SyncFullException] */
    fun create(user: User, collection: String, key: String): R

    fun read(row: R): V

    /** 값을 적는다. null 이면 지운 것이므로 내용을 비운다 */
    fun write(row: R, value: V?)
}

/** 한 사람이 둘 수 있는 개수가 다 찼다. [message] 는 앱에 그대로 간다 */
class SyncFullException(message: String) : IllegalArgumentException(message)
