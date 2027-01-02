package duit.server.domain.event.dto

// 행사 생성·수정 요청의 글 규칙. 길이는 events·hosts 컬럼에 맞춘다
const val MAX_EVENT_TITLE_LENGTH = 255
const val MAX_EVENT_URI_LENGTH = 4_000
const val MAX_HOST_NAME_LENGTH = 255

/** 앱과 관리자 화면이 링크로 여는 주소다. 제보는 로그인 없이 받으므로 javascript: 같은 주소를 받지 않는다 */
const val EVENT_URI_PATTERN = """\s*(?i:https?)://\S[\s\S]*"""
