package duit.server.domain.ward.dto

import duit.server.domain.ward.entity.WardJoinRequest
import duit.server.domain.ward.entity.WardJoinRequestStatus
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.WardVisibility
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime
import java.time.YearMonth

@Schema(description = "내 병동. 들어가 있지 않으면 ward 가 null 이고, 들어가고 싶다고 해 두었으면 request 가 있다")
data class MyWardResponse(
    @field:Schema(nullable = true)
    val ward: WardResponse?,

    @field:Schema(nullable = true)
    val request: MyWardRequestResponse?,
)

@Schema(description = "내 병동 모두와, 들어가고 싶다고 해 둔 병동 모두")
data class MyWardsResponse(
    @field:Schema(description = "들어간 순서")
    val wards: List<WardResponse>,

    @field:Schema(description = "답을 기다리거나 받아들여지지 않은 요청 (최근 것부터)")
    val requests: List<MyWardRequestResponse>,
)

data class WardResponse(
    @field:Schema(example = "가나대학교병원")
    val hospital: String,

    @field:Schema(example = "72병동")
    val name: String,

    @field:Schema(description = "들어올 때 병동을 맡은 사람이 확인하기")
    val approvalRequired: Boolean,

    @field:Schema(description = "누구나 근무표 올리기. false 면 병동을 맡은 사람과 맡긴 사람만 올린다")
    val openUpload: Boolean,

    val me: WardMembershipResponse,

    @field:Schema(description = "들어온 사람 모두 (들어온 순서). 나도 들어 있다")
    val members: List<WardMemberResponse>,

    @field:Schema(description = "마지막 달 근무표에 있는데 아직 들어오지 않은 사람들의 가린 이름", example = "[\"임○아\", \"조○빈\"]")
    val waitingNames: List<String>,

    @field:Schema(description = "들어오고 싶어 하는 사람 (먼저 온 순서). 병동을 맡은 사람에게만 준다")
    val requests: List<WardJoinRequestResponse>,

    @field:Schema(description = "근무표가 올라와 있는 달", example = "[\"2026-12\", \"2027-01\"]")
    val months: List<YearMonth>,
)

@Schema(description = "이 병동에서의 나")
data class WardMembershipResponse(
    @field:Schema(description = "병동 사람 번호", example = "12")
    val memberId: Long,

    @field:Schema(description = "병동에서 보이는 내 이름", example = "김하린")
    val name: String,

    @field:Schema(description = "내가 병동을 맡고 있는지")
    val owner: Boolean,

    @field:Schema(description = "내가 근무표를 올릴 수 있는지")
    val canUpload: Boolean,

    @field:Schema(description = "근무표에서 나를 찾았는지. false 면 새 근무표가 올라와도 내 달력이 채워지지 않는다")
    val inRoster: Boolean,

    @field:Schema(description = "내 근무를 언제부터 보여 줄지")
    val visibility: WardVisibility,

    @field:Schema(description = "새 근무표 알림")
    val rosterAlarm: Boolean,
)

data class WardMemberResponse(
    @field:Schema(description = "병동 사람 번호", example = "13")
    val memberId: Long,

    @field:Schema(example = "강예린")
    val name: String,

    @field:Schema(description = "병동을 맡은 사람")
    val owner: Boolean,

    @field:Schema(description = "병동을 맡은 사람이 근무표를 맡긴 사람")
    val uploader: Boolean,

    @field:Schema(description = "이미 친구면 친구 번호. 아니면 null", example = "31", nullable = true)
    val friendId: Long?,

    @field:Schema(description = "내가 친구 요청을 보내 두었으면 그 번호. 요청을 거둘 때 쓴다", example = "7", nullable = true)
    val friendRequestId: Long?,
)

data class WardJoinRequestResponse(
    @field:Schema(description = "요청 번호", example = "5")
    val id: Long,

    @field:Schema(example = "최유진")
    val name: String,

    @field:Schema(description = "근무표에 있는 이름인지")
    val inRoster: Boolean,

    @field:Schema(description = "초대를 받고 한 요청인지. false 면 병동 이름으로 찾아와 한 요청이다")
    val invited: Boolean,

    val requestedAt: LocalDateTime,
) {
    companion object {
        fun from(request: WardJoinRequest, inRoster: Boolean) =
            WardJoinRequestResponse(request.id!!, request.name, inRoster, request.invited, request.requestedAt)
    }
}

@Schema(description = "내가 들어가고 싶다고 해 둔 병동")
data class MyWardRequestResponse(
    @field:Schema(description = "요청 번호. 거둘 때 쓴다", example = "5")
    val id: Long,

    @field:Schema(example = "가나대학교병원")
    val hospital: String,

    @field:Schema(example = "72병동")
    val name: String,

    @field:Schema(description = "확인해 줄 사람. 초대를 받지 않고 병동 이름으로 찾아가 요청했으면 null", example = "강예린", nullable = true)
    val ownerName: String?,

    @field:Schema(description = "받아들여지지 않았다. 이름을 고쳐 다시 요청할 수 있다")
    val declined: Boolean,

    val requestedAt: LocalDateTime,
) {
    companion object {
        fun from(request: WardJoinRequest, owner: WardMember) = MyWardRequestResponse(
            id = request.id!!,
            hospital = request.ward.hospital,
            name = request.ward.name,
            ownerName = owner.name.takeIf { request.invited },
            declined = request.status == WardJoinRequestStatus.DECLINED,
            requestedAt = request.requestedAt,
        )
    }
}
