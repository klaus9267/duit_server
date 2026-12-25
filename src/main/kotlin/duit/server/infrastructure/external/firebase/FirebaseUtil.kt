package duit.server.infrastructure.external.firebase

import com.google.firebase.auth.AuthErrorCode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.client.RestTemplate
import java.util.concurrent.TimeUnit

@Component
class FirebaseUtil(
    private val firebaseAuth: FirebaseAuth,
    @Value("\${firebase.web-api-key}")
    private val firebaseWebApiKey: String
) {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val restTemplate = RestTemplate()

    /**
     * Email로 Firebase ID Token 생성
     * @param uid 사용자 이메일
     * @return Firebase ID Token
     */
    fun createIdTokenByUid(uid: String): String {
        try {
            // 1. Firebase에서 이메일로 사용자 조회
            val userRecord = firebaseAuth.getUser(uid)
            logger.info("Found Firebase user: ${userRecord.uid}")

            // 2. Custom Token 생성
            val customToken = firebaseAuth.createCustomToken(userRecord.uid)
            logger.info("Created custom token for user: ${userRecord.uid}")

            // 3. Custom Token을 ID Token으로 변환
            val idToken = exchangeCustomTokenForIdToken(customToken)
            logger.info("Successfully created ID token for user: ${userRecord.uid}")

            return idToken
        } catch (e: Exception) {
            logger.error("Failed to create ID token for email: $uid", e)
            throw IllegalStateException("Firebase ID 토큰 생성 실패: ${e.message}", e)
        }
    }

    /**
     * 탈퇴한 회원의 Firebase 계정을 지운다. 탈퇴가 롤백되면 계정이 남아 있어야 하므로 커밋된 뒤에 지우고,
     * 이미 끝난 탈퇴는 되돌릴 수 없으므로 실패해도 예외를 던지지 않는다.
     */
    fun deleteUserAfterCommit(uid: String) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteUserQuietly(uid)
            return
        }
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = deleteUserQuietly(uid)
        })
    }

    // Admin SDK 는 기본 제한 시간이 없다. 앱은 15초 안에 응답이 없으면 탈퇴가 실패한 줄 알므로 기다리는 시간을 자른다.
    // 시간이 지나도 삭제 요청은 SDK 스레드에서 계속된다
    private fun deleteUserQuietly(uid: String) {
        runCatching { firebaseAuth.deleteUserAsync(uid).get(DELETE_USER_WAIT_SECONDS, TimeUnit.SECONDS) }
            .onFailure { e ->
                if ((e.cause as? FirebaseAuthException)?.authErrorCode == AuthErrorCode.USER_NOT_FOUND) return
                // 회원 행이 이미 없어 남은 계정을 찾을 단서가 이 로그뿐이다
                logger.error("탈퇴한 회원의 Firebase 계정 삭제를 확인하지 못했습니다. 남아 있으면 직접 지워야 합니다: uid={}", uid, e)
            }
    }

    /**
     * Custom Token을 ID Token으로 변환
     * Firebase Auth REST API 사용
     */
    private fun exchangeCustomTokenForIdToken(customToken: String): String {
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithCustomToken?key=$firebaseWebApiKey"

        val headers = HttpHeaders().apply {
            contentType = MediaType.APPLICATION_JSON
        }

        val requestBody = mapOf(
            "token" to customToken,
            "returnSecureToken" to true
        )

        val request = HttpEntity(requestBody, headers)

        try {
            val response = restTemplate.postForEntity(url, request, Map::class.java)
            val responseBody = response.body as? Map<*, *>
                ?: throw IllegalStateException("Invalid response from Firebase")

            return responseBody["idToken"] as? String
                ?: throw IllegalStateException("ID token not found in response")
        } catch (e: Exception) {
            logger.error("Failed to exchange custom token for ID token", e)
            throw IllegalStateException("Custom Token 변환 실패: ${e.message}", e)
        }
    }

    companion object {
        private const val DELETE_USER_WAIT_SECONDS = 5L
    }
}
