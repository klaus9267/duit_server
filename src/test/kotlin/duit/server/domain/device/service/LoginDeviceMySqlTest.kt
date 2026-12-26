package duit.server.domain.device.service

import duit.server.application.exception.ApiException
import duit.server.domain.device.dto.LoginDeviceRequest
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.repository.LoginDeviceRepository
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import java.time.LocalDateTime

@DisplayName("로그인한 기기 (MySQL) — 동시 요청")
class LoginDeviceMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var service: LoginDeviceService

    @Autowired
    private lateinit var repository: LoginDeviceRepository

    @AfterEach
    fun clearContext() = SecurityContextHolder.clearContext()

    @Test
    fun `같은 기기가 처음 로그인하는 요청이 겹쳐도 기기는 하나다`() {
        val userId = createUser()

        val sessions = concurrently(6) { service.signIn(userId, PHONE, authTime = 1, opened = true) }

        assertThat(sessions.map { it.getOrThrow() }.distinct()).hasSize(1)
        assertThat(repository.findAllByUserId(userId)).hasSize(1)
    }

    @Test
    fun `여러 사람이 한꺼번에 처음 로그인해도 서로 막지 않는다`() {
        val userIds = List(8) { createUser() }

        val sessions = concurrently(userIds.size) { service.signIn(userIds[it], PHONE, authTime = 1, opened = true) }

        assertThat(sessions.map { it.getOrThrow().deviceId }.distinct()).hasSize(userIds.size)
    }

    @Test
    fun `로그아웃과 자동 로그인이 겹치면 순서와 상관없이 로그아웃이 이긴다`() {
        repeat(5) {
            val userId = createUser()
            val deviceId = service.signIn(userId, PHONE, authTime = 1, opened = true).deviceId

            val (signOut, signIn) = concurrently(2) { index ->
                if (index == 0) {
                    SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(userId, null, emptyList())
                    service.signOut(deviceId)
                } else {
                    service.signIn(userId, PHONE, authTime = 1, opened = true)
                }
            }

            signOut.getOrThrow()
            signIn.exceptionOrNull()?.let { error -> assertThat(error).isInstanceOf(ApiException::class.java) }
            val device = repository.findById(deviceId).get()
            assertThat(device.signedIn).isFalse()
            assertThat(device.sessionNo).isEqualTo(2)
        }
    }

    @Test
    fun `로그아웃한 기기를 다른 서버가 읽어 갈 수 있다`() {
        val userId = createUser()
        val deviceId = service.signIn(userId, PHONE, authTime = 1, opened = true).deviceId
        SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken(userId, null, emptyList())
        val before = LocalDateTime.now().minusSeconds(1)

        service.signOut(deviceId)

        assertThat(service.findSignedOutSince(before).single { it.deviceId == deviceId }.sessionNo).isEqualTo(2)
        assertThat(service.findSignedOutSince(LocalDateTime.now().plusMinutes(1))).isEmpty()
    }

    companion object {
        private val PHONE = LoginDeviceRequest(key = "phone-key-0123456789", name = "iPhone 16", platform = DevicePlatform.IPHONE)
    }
}
