package duit.server.domain.subscription.controller

import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.service.SubscriptionService
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("POST /api/v1/subscriptions - 키워드 구독 입력 규칙")
class SubscriptionKeywordIntegrationTest : IntegrationTestSupport() {

    private lateinit var user: User

    @BeforeEach
    fun setUp() {
        user = TestFixtures.user(nickname = "키워드구독자", providerId = "keyword-rules")
        entityManager.persist(user)
        entityManager.flush()
    }

    @Test
    fun `앞뒤 공백을 지우고 연속 공백을 하나로 줄여 저장한다`() {
        create(SubscriptionType.JOB_KEYWORD, "  서울   간호사 ")
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.keyword").value("서울 간호사"))
    }

    @Test
    fun `순서·띄어쓰기·대소문자만 다른 같은 단어 묶음은 중복이다`() {
        create(SubscriptionType.JOB_KEYWORD, "서울 ICU").andExpect(status().isCreated)

        create(SubscriptionType.JOB_KEYWORD, "icu  서울").andExpect(status().isBadRequest)
        // 행사 키워드는 따로 센다
        create(SubscriptionType.EVENT_KEYWORD, "서울 ICU").andExpect(status().isCreated)
    }

    @Test
    fun `글자·숫자가 없거나 50자를 넘는 키워드는 400`() {
        create(SubscriptionType.JOB_KEYWORD, "?!").andExpect(status().isBadRequest)
        create(SubscriptionType.EVENT_KEYWORD, "가".repeat(51)).andExpect(status().isBadRequest)
        create(SubscriptionType.EVENT_KEYWORD, "가".repeat(50)).andExpect(status().isCreated)
    }

    @Test
    fun `한 사람이 만들 수 있는 수를 넘으면 409 이고, 하나 지우면 다시 만들 수 있다`() {
        val subscriptions = List(SubscriptionService.MAX_PER_USER) {
            Subscription(user = user, type = SubscriptionType.EVENT_KEYWORD, keyword = "단어$it").also(entityManager::persist)
        }
        entityManager.flush()

        create(SubscriptionType.JOB_KEYWORD, "서울").andExpect(status().isConflict)

        entityManager.remove(subscriptions.first())
        create(SubscriptionType.JOB_KEYWORD, "서울").andExpect(status().isCreated)
    }

    private fun create(type: SubscriptionType, keyword: String): ResultActions =
        mockMvc.perform(
            post("/api/v1/subscriptions")
                .header("Authorization", authHeader(user.id!!))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("type" to type.name, "keyword" to keyword)))
        )
}
