package duit.server.support

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.YearMonth
import java.util.UUID

/** 병동 테스트가 함께 쓰는 요청. 병동은 회원을 지워도 남으므로 [hospital] 을 테스트마다 다르게 짓는다 */
class WardClient(
    private val objectMapper: ObjectMapper,
    private val call: (HttpMethod, String, Long?, Any?) -> ResultActions,
) {
    val hospital = "가나대학교병원 ${UUID.randomUUID().toString().take(8)}"

    fun create(
        userId: Long,
        name: String = "72병동",
        myName: String = "강예린",
        approvalRequired: Boolean = false,
        openUpload: Boolean = true,
        hospital: String = this.hospital,
    ): ResultActions = call(
        POST, "/api/v1/wards", userId,
        mapOf(
            "hospital" to hospital, "name" to name, "myName" to myName,
            "approvalRequired" to approvalRequired, "openUpload" to openUpload,
        ),
    )

    /** [userId] 가 맡은 병동을 만들고 초대 링크에 들어가는 값을 준다 */
    fun open(userId: Long, myName: String = "강예린", approvalRequired: Boolean = false, openUpload: Boolean = true): String {
        create(userId, myName = myName, approvalRequired = approvalRequired, openUpload = openUpload).andExpect(status().isCreated)
        return invite(userId)["url"].textValue().substringAfterLast('/')
    }

    fun invite(userId: Long): JsonNode = call(GET, "/api/v1/ward/invite", userId, null).andExpect(status().isOk).json()

    fun join(token: String, userId: Long, name: String, visibility: String = "JOINED_MONTH"): ResultActions =
        call(POST, "/api/v1/wards/open/$token/join", userId, mapOf("name" to name, "visibility" to visibility))

    fun apply(userId: Long, name: String = "72병동", myName: String = "최유진"): ResultActions =
        call(POST, "/api/v1/wards/join-requests", userId, mapOf("hospital" to hospital, "name" to name, "myName" to myName))

    fun mine(userId: Long): JsonNode = call(GET, "/api/v1/ward", userId, null).andExpect(status().isOk).json()

    /** @param rows 이름마다 1일부터의 근무 종류 ID. `D E - O` 처럼 띄어 쓰고 빈 날은 `-` 로 적는다 */
    fun upload(userId: Long, month: YearMonth, vararg rows: Pair<String, String>, types: List<Map<String, Any?>> = emptyList()): ResultActions =
        call(
            PUT, "/api/v1/ward/rosters/$month", userId,
            mapOf(
                "types" to types,
                "rows" to rows.map { (name, duties) -> mapOf("name" to name, "duties" to duties.split(' ').map { id -> id.takeIf { it != "-" } }) },
            ),
        )

    fun roster(userId: Long, month: YearMonth): JsonNode =
        call(GET, "/api/v1/ward/rosters/$month", userId, null).andExpect(status().isOk).json()

    private fun ResultActions.json(): JsonNode = objectMapper.readTree(andReturn().response.getContentAsString(Charsets.UTF_8))
}
