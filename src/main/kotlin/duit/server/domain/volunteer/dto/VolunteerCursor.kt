package duit.server.domain.volunteer.dto

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import duit.server.application.common.RequestDates
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Base64

/** 봉사 피드 커서. 정렬값 + id 를 Base64(JSON) 로 싼다 */
sealed interface VolunteerCursor {
    data class Deadline(val recruitEndDate: LocalDate, val id: Long) : VolunteerCursor
    data class Latest(val lastPostedAt: LocalDateTime, val id: Long) : VolunteerCursor
    data class Distance(val distanceMeters: Long, val id: Long) : VolunteerCursor

    fun encode(): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(objectMapper.writeValueAsBytes(this))

    companion object {
        private val objectMapper = ObjectMapper().registerKotlinModule().registerModule(JavaTimeModule()).registerModule(RequestDates.cursorModule())

        fun decode(encoded: String, sort: VolunteerSort): VolunteerCursor = try {
            val json = Base64.getUrlDecoder().decode(encoded)
            when (sort) {
                VolunteerSort.DEADLINE -> objectMapper.readValue(json, Deadline::class.java)
                VolunteerSort.LATEST -> objectMapper.readValue(json, Latest::class.java)
                VolunteerSort.DISTANCE -> objectMapper.readValue(json, Distance::class.java)
            }
        } catch (e: Exception) {
            throw IllegalArgumentException("유효하지 않은 커서입니다", e)
        }
    }
}
