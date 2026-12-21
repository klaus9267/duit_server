package duit.server.domain.assistant.service

import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 비서의 시계 (한국 시각). 하루 한도·날짜 계산이 서버 시간대에 흔들리지 않게 한 곳에서 읽는다 */
@Component
class AssistantClock {
    fun now(): LocalDateTime = LocalDateTime.now(ZONE)

    fun today(): LocalDate = LocalDate.now(ZONE)

    companion object {
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }
}
