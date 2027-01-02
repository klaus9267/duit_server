package duit.server.application.common

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.BeanDescription
import com.fasterxml.jackson.databind.DeserializationConfig
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonDeserializer
import com.fasterxml.jackson.databind.Module
import com.fasterxml.jackson.databind.deser.BeanDeserializerModifier
import com.fasterxml.jackson.databind.deser.std.DelegatingDeserializer
import com.fasterxml.jackson.databind.module.SimpleModule
import duit.server.application.exception.ApiException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAccessor

/** 요청에 적힌 날짜가 DB 가 다룰 수 있는 것인지 살핀다. 벗어난 날로 찾거나 저장하면 서버 오류가 난다 */
object RequestDates {
    /** 사용자가 적는 날짜. 받은 날에 하루이틀을 더해 찾는 곳도 있어 DB 의 범위보다 좁다 */
    private val YEARS = 1900..2100

    /** DB 가 다루는 날짜. 커서는 저장된 날짜를 그대로 담으므로 여기까지 받는다 */
    private val STORABLE_YEARS = 1000..9999

    private val DATE_TYPES = setOf(LocalDate::class.java, LocalDateTime::class.java, YearMonth::class.java)

    fun <T : TemporalAccessor> requireAllowed(date: T): T = date.also { requireIn(YEARS, it) }

    fun bodyModule(): Module = moduleFor(YEARS)

    fun cursorModule(): Module = moduleFor(STORABLE_YEARS)

    private fun requireIn(years: IntRange, date: TemporalAccessor) {
        if (date.get(ChronoField.YEAR) !in years) throw ApiException(ErrorCode.INVALID_REQUEST, "날짜가 너무 옛날이거나 너무 먼 훗날입니다")
    }

    private fun moduleFor(years: IntRange): Module = SimpleModule("RequestDates").setDeserializerModifier(
        object : BeanDeserializerModifier() {
            override fun modifyDeserializer(config: DeserializationConfig, description: BeanDescription, deserializer: JsonDeserializer<*>): JsonDeserializer<*> =
                if (description.beanClass in DATE_TYPES) CheckedDate(deserializer, years) else deserializer
        },
    )

    private class CheckedDate(delegate: JsonDeserializer<*>, private val years: IntRange) : DelegatingDeserializer(delegate) {
        override fun newDelegatingInstance(delegate: JsonDeserializer<*>) = CheckedDate(delegate, years)

        override fun deserialize(parser: JsonParser, context: DeserializationContext): Any? =
            super.deserialize(parser, context)?.also { requireIn(years, it as TemporalAccessor) }
    }
}
