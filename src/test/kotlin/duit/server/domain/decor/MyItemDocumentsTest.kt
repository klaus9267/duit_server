package duit.server.domain.decor

import duit.server.domain.plus.service.PlusSubscriptionWriter
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncRejectionCode
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.domain.sync.dto.SyncSide
import duit.server.domain.sync.service.SyncDocumentStore
import duit.server.domain.sync.service.SyncLedger
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("내 소품 칸")
class MyItemDocumentsTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var syncLedger: SyncLedger

    @Autowired
    private lateinit var plusSubscriptionWriter: PlusSubscriptionWriter

    private var userId: Long = 0
    private var now = System.currentTimeMillis() - 1_000_000

    @BeforeEach
    fun setUp() {
        val user = TestFixtures.user().also(entityManager::persist)
        entityManager.flush()
        userId = user.id!!
    }

    @Test
    fun `무료는 열 칸이고, 넘은 것만 칸이 없다고 돌려준다`() {
        val response = push((1..11).map { item(it) })

        val rejection = response.rejected.single()
        assertThat(rejection.key).isEqualTo(key(11))
        assertThat(rejection.code).isEqualTo(SyncRejectionCode.FULL)
        assertThat(rejection.message).isEqualTo("10개까지 둘 수 있습니다")
        assertThat(liveKeys()).containsExactlyInAnyOrderElementsOf((1..10).map(::key))
    }

    @Test
    fun `잘못된 값은 칸이 없는 것과 다른 까닭으로 돌려준다`() {
        val rejection = push(listOf(change(key(1), """{"name":"그림이 없는 소품"}"""))).rejected.single()

        assertThat(rejection.code).isEqualTo(SyncRejectionCode.INVALID)
        assertThat(rejection.message).isEqualTo("image 가 있어야 합니다")
    }

    @Test
    fun `하나를 지우고 새로 만든 것을 함께 보내면 적힌 순서와 상관없이 받는다`() {
        push((1..10).map { item(it) })

        assertThat(push(listOf(item(11), deletion(1))).rejected).isEmpty()

        assertThat(liveKeys()).containsExactlyInAnyOrderElementsOf((2..11).map(::key))
    }

    @Test
    fun `칸이 꽉 차도 있던 소품은 고칠 수 있다`() {
        push((1..10).map { item(it) })

        assertThat(push(listOf(item(3, name = "새 이름"))).rejected).isEmpty()

        assertThat(items().getValue(key(3)).name).isEqualTo("새 이름")
    }

    @Test
    fun `지운 소품을 되살릴 때도 칸을 본다`() {
        push((1..10).map { item(it) })
        push(listOf(deletion(1)))
        push(listOf(item(11)))

        assertThat(push(listOf(item(1))).rejected.single().code).isEqualTo(SyncRejectionCode.FULL)

        push(listOf(deletion(11)))
        assertThat(push(listOf(item(1))).rejected).isEmpty()
        assertThat(liveKeys()).containsExactlyInAnyOrderElementsOf((1..10).map(::key))
    }

    @Test
    fun `다른 기기가 지운 것을 모르고 늦게 보낸 이름은 칸이 아니라 지운 것에 진다`() {
        val cursor = push((1..10).map { item(it) }).cursor
        val late = item(1, name = "늦게 온 이름")
        push(listOf(deletion(1)))
        push(listOf(item(11)))

        val response = push(listOf(late), deviceId = 2, cursor = cursor)

        assertThat(response.rejected).isEmpty()
        assertThat(response.conflicts.single().kept).isEqualTo(SyncSide.STORED)
    }

    @Test
    fun `플러스는 백 칸이고, 끝나도 만든 것은 그대로 두고 새로 만들 때만 칸을 본다`() {
        plusSubscriptionWriter.give(userId, LocalDate.now().plusDays(1))
        assertThat(push((1..101).map { item(it) }).rejected.map { it.key }).containsExactly(key(101))

        plusSubscriptionWriter.takeBack(userId)

        assertThat(liveKeys()).hasSize(100)
        assertThat(push(listOf(item(2, name = "고친 이름"))).rejected).isEmpty()
        assertThat(push(listOf(item(102))).rejected.single().message).isEqualTo("10개까지 둘 수 있습니다")

        push((1..90).map { deletion(it) })
        assertThat(push(listOf(item(102))).rejected.single().code).`as`("열 개가 남으면 아직 칸이 없다").isEqualTo(SyncRejectionCode.FULL)
        push(listOf(deletion(91)))
        assertThat(push(listOf(item(102))).rejected).isEmpty()
    }

    @Test
    fun `만들고 지우기를 되풀이해도 줄이 끝없이 늘지 않는다`() {
        push(listOf(item(1)))
        entityManager.flush()
        entityManager.createNativeQuery(
            """
            INSERT INTO sync_documents (user_id, collection, item_key, body, revision, changed_revision, changed_at, deleted)
            SELECT :userId, 'myItems', CONCAT('myDeleted', x), '{}', 1, 1, 1, TRUE FROM SYSTEM_RANGE(1, ${SyncDocumentStore.MAX_ROWS - 1})
            """
        ).setParameter("userId", userId).executeUpdate()

        assertThat(push(listOf(item(2))).rejected.single().code).isEqualTo(SyncRejectionCode.FULL)
        assertThat(push(listOf(item(1, name = "고치기"))).rejected).isEmpty()
        assertThat(push(listOf(change("main", "{}")), "decorSettings").rejected).`as`("다른 종류는 막지 않는다").isEmpty()
    }

    private fun key(number: Int) = "myItem${"%04d".format(number)}"

    private fun item(number: Int, name: String = "소품 $number") =
        change(key(number), """{"name":"$name","look":"so","image":"${"%064x".format(number)}","madeAt":1798300799000}""")

    private fun deletion(number: Int) = change(key(number), "null")

    private fun change(key: String, value: String) = SyncChangeRequest(key, changedAt = ++now, value = objectMapper.readTree(value))

    private fun push(
        changes: List<SyncChangeRequest>,
        collection: String = "myItems",
        deviceId: Long = 1,
        cursor: String? = null,
    ): SyncResponse = syncLedger.exchange(
        userId, deviceId, SyncRequest(cursor = cursor, sentAt = System.currentTimeMillis(), changes = mapOf(collection to changes)),
    ).also {
        entityManager.flush()
        entityManager.clear()
    }

    private fun items(): Map<String, MyItem> =
        syncLedger.pull(userId, cursor = null).changes.getValue("myItems").mapNotNull { change -> change.value?.let { change.key to it as MyItem } }.toMap()

    private fun liveKeys(): Set<String> = items().keys
}
