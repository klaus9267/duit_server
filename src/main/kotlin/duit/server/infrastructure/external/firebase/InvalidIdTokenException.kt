package duit.server.infrastructure.external.firebase

/** 만료됐거나 잘못된 Firebase ID 토큰. 공개 키를 아직 받지 못한 것 같은 서버 사정과 구분한다 */
class InvalidIdTokenException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)
