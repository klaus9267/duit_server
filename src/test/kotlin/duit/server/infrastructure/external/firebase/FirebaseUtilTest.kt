package duit.server.infrastructure.external.firebase

import com.google.api.core.ApiFuture
import com.google.api.core.ApiFutures
import com.google.firebase.auth.FirebaseAuth
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionSynchronizationUtils
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@DisplayName("FirebaseUtil.deleteUserAfterCommit")
class FirebaseUtilTest {

    private val firebaseAuth = mockk<FirebaseAuth>()
    private val firebaseUtil = FirebaseUtil(firebaseAuth, "test-key")

    @AfterEach
    fun clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization()
    }

    @Test
    fun `트랜잭션 안에서는 커밋된 뒤에만 계정을 지운다`() {
        every { firebaseAuth.deleteUserAsync("uid") } returns ApiFutures.immediateFuture(null)
        TransactionSynchronizationManager.initSynchronization()

        firebaseUtil.deleteUserAfterCommit("uid")

        verify(exactly = 0) { firebaseAuth.deleteUserAsync(any()) }
        TransactionSynchronizationUtils.triggerAfterCommit()
        verify(exactly = 1) { firebaseAuth.deleteUserAsync("uid") }
    }

    @Test
    fun `Firebase 응답이 늦으면 앱이 포기하기 전에 기다림을 끝낸다`() {
        val pending = mockk<ApiFuture<Void>>()
        every { pending.get(any(), any()) } throws TimeoutException()
        every { firebaseAuth.deleteUserAsync("uid") } returns pending

        assertDoesNotThrow { firebaseUtil.deleteUserAfterCommit("uid") }

        verify(exactly = 1) { pending.get(5, TimeUnit.SECONDS) }
    }
}
