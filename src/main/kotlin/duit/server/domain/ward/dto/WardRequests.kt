package duit.server.domain.ward.dto

import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardPerson
import duit.server.domain.ward.entity.WardVisibility
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

private const val NAME_EXAMPLE = "김하린"
private const val NAME_DESCRIPTION = "근무표에 적힌 내 이름. 병동에서 이 이름으로 보인다"
private const val VISIBILITY_DESCRIPTION =
    "내 근무를 병동에 언제부터 보여 줄지. JOINED_MONTH = 들어온 달부터, TODAY = 오늘부터(지난 근무는 보이지 않는다), ALL = 예전 것도"

data class WardCreateRequest(
    @field:NotBlank(message = "병원 이름을 적어 주세요")
    @field:Size(max = Ward.HOSPITAL_LENGTH, message = "병원 이름이 너무 깁니다")
    @field:Schema(example = "가나대학교병원")
    val hospital: String,

    @field:Size(min = Ward.MIN_NAME_LENGTH, max = Ward.NAME_LENGTH, message = "병동 이름은 ${Ward.MIN_NAME_LENGTH}~${Ward.NAME_LENGTH}자여야 합니다")
    @field:Schema(example = "72병동")
    val name: String,

    @field:NotBlank(message = "이름을 적어 주세요")
    @field:Size(max = WardPerson.NAME_LENGTH, message = "이름이 너무 깁니다")
    @field:Schema(description = NAME_DESCRIPTION, example = NAME_EXAMPLE)
    val myName: String,

    @field:Schema(description = VISIBILITY_DESCRIPTION)
    val visibility: WardVisibility = WardVisibility.JOINED_MONTH,

    @field:Schema(description = "들어올 때 내가 확인하기")
    val approvalRequired: Boolean = true,

    @field:Schema(description = "누구나 근무표 올리기. false 면 나와 맡긴 사람만")
    val openUpload: Boolean = true,
)

@Schema(description = "이미 있는 병동에 들어가고 싶다고 하기")
data class WardApplyRequest(
    @field:NotBlank(message = "병원 이름을 적어 주세요")
    @field:Schema(example = "가나대학교병원")
    val hospital: String,

    @field:NotBlank(message = "병동 이름을 적어 주세요")
    @field:Schema(example = "71병동")
    val name: String,

    @field:NotBlank(message = "이름을 적어 주세요")
    @field:Size(max = WardPerson.NAME_LENGTH, message = "이름이 너무 깁니다")
    @field:Schema(description = NAME_DESCRIPTION, example = NAME_EXAMPLE)
    val myName: String,

    @field:Schema(description = VISIBILITY_DESCRIPTION)
    val visibility: WardVisibility = WardVisibility.JOINED_MONTH,
)

data class WardJoinRequestBody(
    @field:NotBlank(message = "이름을 적어 주세요")
    @field:Size(max = WardPerson.NAME_LENGTH, message = "이름이 너무 깁니다")
    @field:Schema(description = NAME_DESCRIPTION, example = NAME_EXAMPLE)
    val name: String,

    @field:Schema(description = VISIBILITY_DESCRIPTION)
    val visibility: WardVisibility = WardVisibility.JOINED_MONTH,
)

data class WardNameRequest(
    @field:NotBlank(message = "이름을 적어 주세요")
    @field:Size(max = WardPerson.NAME_LENGTH, message = "이름이 너무 깁니다")
    @field:Schema(description = "근무표에 적힌 내 이름", example = NAME_EXAMPLE)
    val name: String,
)

data class WardCodeRequest(
    @field:NotBlank(message = "초대 코드를 넣어 주세요")
    @field:Size(max = 20, message = "초대 코드는 여섯 글자입니다")
    @field:Schema(description = "여섯 글자 초대 코드. 소문자와 빈칸은 알아서 고쳐 읽는다", example = "724K9P")
    val code: String,
)

data class WardRulesRequest(
    @field:Schema(description = "들어올 때 내가 확인하기")
    val approvalRequired: Boolean,

    @field:Schema(description = "누구나 근무표 올리기. false 면 나와 맡긴 사람만")
    val openUpload: Boolean,
)

data class WardMembershipRequest(
    @field:Schema(description = VISIBILITY_DESCRIPTION)
    val visibility: WardVisibility,

    @field:Schema(description = "새 근무표 알림")
    val rosterAlarm: Boolean,
)

data class WardUploaderRequest(
    @field:Schema(description = "이 사람에게 근무표 올리는 일을 맡기는지")
    val uploader: Boolean,
)

data class WardLeaveRequest(
    @field:Schema(description = "내가 병동을 맡고 있고 다른 사람이 있으면, 이어서 맡을 사람의 번호", example = "13", nullable = true)
    val successorId: Long? = null,
)
