package duit.server.domain.ward.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.domain.common.extensions.tidied
import duit.server.domain.ward.dto.AdminWardResponse
import duit.server.domain.ward.dto.WardOptOutRequest
import duit.server.domain.ward.dto.WardOptOutResponse
import duit.server.domain.ward.repository.WardRepository
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.time.YearMonth

/** 듀잇을 쓰지 않는 사람이 근무표에서 빼 달라고 하면 운영자가 여기서 뺀다 */
@Service
class AdminWardService(
    private val wardRepository: WardRepository,
    private val wardPeople: WardPeople,
    private val wardNames: WardNames,
    private val wardTransaction: WardTransaction,
) {

    fun search(keyword: String): List<AdminWardResponse> = wardRepository.search(keyword.tidied(), Limit.of(MAX_RESULTS))

    fun updateOptOut(wardId: Long, request: WardOptOutRequest, now: LocalDateTime = LocalDateTime.now()): WardOptOutResponse {
        val name = WardNames.tidy(request.name)
        if (!wardNames.available) throw ApiException(ErrorCode.FEATURE_NOT_READY)
        val removedMonths: List<YearMonth> = wardTransaction.run(wardId) { locked ->
            if (request.optedOut) return@run wardPeople.optOut(locked, name, now)
            wardPeople.cancelOptOut(locked, name)
            emptyList()
        }
        return WardOptOutResponse(request.optedOut, removedMonths)
    }

    companion object {
        private const val MAX_RESULTS = 50
    }
}
