package duit.server.domain.diary

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.security.MessageDigest
import java.util.HexFormat

/** 한 기기가 부르는 잠근 일지 API. [authorization] 이 null 이면 로그인하지 않은 요청이다 */
class DiaryApi(
    private val mockMvc: MockMvc,
    private val objectMapper: ObjectMapper,
    private val authorization: String?,
    private val vaultId: String,
) {

    fun getVault(): ResultActions = perform(get("/api/v1/diary/vault"))

    fun turnOn(
        vaultId: String = this.vaultId,
        passwordKey: Map<String, Any?> = wrappedKey(1),
        recoveryKey: Map<String, Any?> = wrappedKey(2),
    ): ResultActions = perform(
        post("/api/v1/diary/vault"),
        mapOf("vaultId" to vaultId, "passwordKey" to passwordKey, "recoveryKey" to recoveryKey),
    )

    fun changeKeys(
        keyVersion: Int,
        passwordKey: Map<String, Any?>? = null,
        recoveryKey: Map<String, Any?>? = null,
        vaultId: String = this.vaultId,
    ): ResultActions = perform(
        put("/api/v1/diary/vault/keys"),
        mapOf("vaultId" to vaultId, "keyVersion" to keyVersion, "passwordKey" to passwordKey, "recoveryKey" to recoveryKey),
    )

    fun turnOff(vaultId: String = this.vaultId): ResultActions = perform(delete("/api/v1/diary/vault").param("vaultId", vaultId))

    fun open(vaultId: String = this.vaultId): ResultActions = perform(post("/api/v1/diary/vault/open"), mapOf("vaultId" to vaultId))

    fun lock(deviceId: Long): ResultActions = perform(delete("/api/v1/diary/vault/open/$deviceId"))

    fun requestSync(
        changes: List<Map<String, Any?>> = emptyList(),
        cursor: String? = null,
        more: Boolean = false,
        vaultId: String = this.vaultId,
    ): ResultActions = perform(
        post("/api/v1/diary/sync"),
        mapOf("vaultId" to vaultId, "cursor" to cursor, "changes" to changes, "more" to more),
    )

    /** [requestSync] 가 성공했을 때의 본문 */
    fun sync(vararg changes: Map<String, Any?>, cursor: String? = null, more: Boolean = false): JsonNode =
        sync(changes.toList(), cursor, more)

    fun sync(changes: List<Map<String, Any?>>, cursor: String? = null, more: Boolean = false): JsonNode =
        requestSync(changes, cursor, more).andExpect(status().isOk).json()

    fun putPhoto(content: ByteArray, hash: String = hashOf(content)): ResultActions =
        perform(put("/api/v1/diary/photos/$hash").contentType(MediaType.APPLICATION_OCTET_STREAM).content(content))

    fun getPhoto(hash: String, accept: MediaType = MediaType.ALL): ResultActions =
        perform(get("/api/v1/diary/photos/$hash").accept(accept))

    fun getDevices(): JsonNode = perform(get("/api/v1/devices")).andExpect(status().isOk).json()

    private fun perform(request: MockHttpServletRequestBuilder, body: Any? = null): ResultActions {
        authorization?.let { request.header("Authorization", it) }
        body?.let { request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(it)) }
        return mockMvc.perform(request)
    }

    private fun ResultActions.json(): JsonNode = objectMapper.readTree(andReturn().response.contentAsByteArray)

    companion object {
        /** 비밀번호나 복구 코드로 감싼 열쇠. [seed] 가 다르면 다른 열쇠다 */
        fun wrappedKey(seed: Int): Map<String, Any?> = mapOf(
            "salt" to ByteArray(16) { seed.toByte() },
            "memoryKib" to 65_536,
            "iterations" to 3,
            "parallelism" to 1,
            "wrappedKey" to ByteArray(61) { seed.toByte() },
        )

        /** 쓰거나 지운 장 하나. [body] 가 null 이면 지운다 */
        fun change(id: String, baseVersion: Int, body: ByteArray?, photoHash: String? = null): Map<String, Any?> =
            mapOf("id" to id, "baseVersion" to baseVersion, "body" to body, "photoHash" to photoHash)

        fun hashOf(content: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content))
    }
}
