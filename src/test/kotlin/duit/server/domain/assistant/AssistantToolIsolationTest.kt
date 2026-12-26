package duit.server.domain.assistant

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.domain.assistant.tool.AssistantTool
import duit.server.domain.assistant.tool.AssistantToolRegistry
import duit.server.domain.duty.service.SharedDutyReader
import duit.server.support.IntegrationTestSupport
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * 격리는 "모델이 다른 사용자를 고를 방법이 아예 없다" 로 지킨다. 도구 인자에 사용자를 가리키는 칸이 없고,
 * 도구는 늘 질문한 사용자의 일반 권한으로만 돈다는 것을 확인한다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = ["assistant.enabled=true"])
@Import(ScriptedLlmConfig::class)
@DisplayName("AI 비서 도구 격리")
class AssistantToolIsolationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var registry: AssistantToolRegistry

    @Autowired
    private lateinit var tools: List<AssistantTool>

    @AfterEach
    fun clearSecurity() = SecurityContextHolder.clearContext()

    @Test
    fun `어떤 도구도 사용자·계정을 가리키는 인자를 받지 않는다`() {
        val forbidden = Regex("(?i)^(user|owner|member|account|author|uid|login)([_-]?(id|ids|no|key))?$|email|phone|password|token|session")
        registry.definitions.forEach { definition ->
            val names = propertyNames(definition.parameters)
            val leaked = names.filter(forbidden::containsMatchIn)
            assertTrue(leaked.isEmpty(), "${definition.name} 도구가 사용자를 가리키는 인자를 받는다: $leaked")
            assertEquals("object", definition.parameters.path("type").asText(), definition.name)
            assertTrue(definition.description.isNotBlank(), definition.name)
        }
    }

    @Test
    fun `도구 목록은 정해진 순서로 모두 등록되고, 쓰기 도구는 스크립트에서 부를 수 없다`() {
        assertEquals(AssistantToolRegistry.ORDER, registry.definitions.map { it.name })
        val writes = setOf("update_bookmarks", "subscribe", "unsubscribe", "remember", "forget", "render_widget", "run_script", "decline_answer")
        assertEquals(AssistantToolRegistry.ORDER.toSet() - writes, registry.readOnlyNames)
    }

    @Test
    fun `친구와 병동의 근무, 일지를 읽는 도구는 없다`() {
        val closed = listOf("friend", "ward", "diary", "link").map { "duit.server.domain.$it." }
        tools.forEach { tool ->
            val dependencies = tool.javaClass.constructors.flatMap { it.parameterTypes.toList() }
            val reached = dependencies.filter { type -> type == SharedDutyReader::class.java || closed.any(type.name::startsWith) }
            assertTrue(reached.isEmpty(), "${tool.name} 도구가 남의 근무나 일지를 읽을 수 있다: $reached")
        }
    }

    @Test
    fun `도구는 관리자가 물어도 그 사용자의 일반 권한으로만 돌고, 끝나면 원래 인증으로 돌아간다`() {
        val admin = UsernamePasswordAuthenticationToken(1L, null, listOf(SimpleGrantedAuthority("ROLE_ADMIN"), SimpleGrantedAuthority("ROLE_USER")))
        SecurityContextHolder.getContext().authentication = admin

        val inside = AssistantUserScope.ofVerifiedOwner(1L).run { SecurityContextHolder.getContext().authentication }

        assertEquals(1L, inside.principal)
        assertEquals(listOf("ROLE_USER"), inside.authorities.map { it.authority })
        assertEquals(admin, SecurityContextHolder.getContext().authentication)

        SecurityContextHolder.clearContext()
        AssistantUserScope.ofVerifiedOwner(2L).run { Unit }
        assertNull(SecurityContextHolder.getContext().authentication, "익명 스레드에 인증을 남기지 않는다")
    }

    @Test
    fun `도구 설명은 프롬프트를 크게 늘리지 않는다`() {
        val chars = registry.definitions.sumOf { it.description.length + it.parameters.toString().length }
        assertTrue(chars < 16_000, "도구 정의가 너무 길다: ${chars}자")
    }

    private fun propertyNames(schema: JsonNode): List<String> {
        val names = mutableListOf<String>()
        fun visit(node: JsonNode) {
            node.get("properties")?.fields()?.forEach { (name, child) ->
                names += name
                visit(child)
            }
            node.get("items")?.let(::visit)
            listOf("anyOf", "oneOf", "allOf").forEach { key -> node.get(key)?.forEach(::visit) }
        }
        visit(schema)
        return names
    }
}
