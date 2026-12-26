package duit.server.domain.common.extensions

import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.dao.CannotAcquireLockException
import org.springframework.transaction.support.TransactionTemplate
import java.sql.SQLException

@DisplayName("엇갈린 트랜잭션을 한 번 더 하기")
class TransactionExtensionsTest {

    private val transactionTemplate = TransactionTemplate(mockk(relaxed = true))
    private var attempts = 0

    @Test
    fun `다른 요청과 엇갈려 되돌려지면 처음부터 한 번 더 한다`() {
        val result = transactionTemplate.executeRetryingDeadlock { if (++attempts == 1) throw failure(DEADLOCK) else "끝" }

        assertThat(result).isEqualTo("끝")
        assertThat(attempts).isEqualTo(2)
    }

    @Test
    fun `두 번째도 엇갈리면 그 예외를 던진다`() {
        assertThatThrownBy { transactionTemplate.executeRetryingDeadlock { attempts++; throw failure(DEADLOCK) } }
            .isInstanceOf(CannotAcquireLockException::class.java)
        assertThat(attempts).isEqualTo(2)
    }

    @Test
    fun `오래 기다리다 실패한 것은 다시 하지 않는다`() {
        assertThatThrownBy { transactionTemplate.executeRetryingDeadlock { attempts++; throw failure(LOCK_WAIT_TIMEOUT) } }
            .isInstanceOf(CannotAcquireLockException::class.java)
        assertThat(attempts).isEqualTo(1)
    }

    @Test
    fun `결과가 null 이어도 된다`() {
        assertThat(transactionTemplate.executeRetryingDeadlock<String?> { null }).isNull()
    }

    private fun failure(sqlState: String) = CannotAcquireLockException("잠금 실패", SQLException("lock", sqlState))

    private companion object {
        const val DEADLOCK = "40001"
        const val LOCK_WAIT_TIMEOUT = "41000"
    }
}
