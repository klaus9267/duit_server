package duit.server.domain.common.extensions

import java.time.LocalDateTime
import java.time.ZoneId

/** 서버 시간대로 적은 시각을 epoch 밀리초로 바꾼다. 시간대가 다를 수 있는 기기에 시점을 줄 때 쓴다 */
fun LocalDateTime.toEpochMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
