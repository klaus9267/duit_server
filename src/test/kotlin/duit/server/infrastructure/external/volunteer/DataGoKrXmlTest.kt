package duit.server.infrastructure.external.volunteer

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class DataGoKrXmlTest {

    @Test
    fun `항목이 하나면 객체로 와도 목록으로 읽는다`() {
        val page = DataGoKrXml.parse(
            "<response><header><resultCode>00</resultCode></header><body><items><item><a>1</a><b/></item></items><totalCount>1</totalCount></body></response>"
        )

        assertThat(page.totalCount).isEqualTo(1)
        assertThat(page.items).containsExactly(mapOf("a" to "1", "b" to ""))
    }

    @Test
    fun `XML 에 쓸 수 없는 제어문자를 지운다`() {
        val page = DataGoKrXml.parse(
            "<response><header><resultCode>00</resultCode></header><body><items><item><a>x\u0001y</a></item></items></body></response>"
        )

        assertThat(page.items.single()["a"]).isEqualTo("x y")
    }

    @Test
    fun `게이트웨이 한도 초과는 QuotaExceededException, 다른 오류는 IllegalStateException`() {
        assertThatThrownBy {
            DataGoKrXml.parse(
                "<OpenAPI_ServiceResponse><cmmMsgHeader><returnAuthMsg>LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR</returnAuthMsg><returnReasonCode>22</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>"
            )
        }.isInstanceOf(QuotaExceededException::class.java)

        assertThatThrownBy {
            DataGoKrXml.parse(
                "<OpenAPI_ServiceResponse><cmmMsgHeader><returnAuthMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</returnAuthMsg><returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>"
            )
        }.isInstanceOf(IllegalStateException::class.java)

        assertThatThrownBy {
            DataGoKrXml.parse("<response><header><resultCode>99</resultCode><resultMsg>ERR</resultMsg></header></response>")
        }.isInstanceOf(IllegalStateException::class.java)
    }
}
