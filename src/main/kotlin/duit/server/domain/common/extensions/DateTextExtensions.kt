package duit.server.domain.common.extensions

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** 알림에 쓰는 날짜: `1월 3일(일)` */
fun LocalDate.toKoreanText(): String = "${monthValue}월 ${dayOfMonth}일(${dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)})"

/** 알림에 쓰는 시각: `14시`, `14시 30분` */
fun LocalTime.toKoreanText(): String = if (minute == 0) "${hour}시" else "${hour}시 ${minute}분"
