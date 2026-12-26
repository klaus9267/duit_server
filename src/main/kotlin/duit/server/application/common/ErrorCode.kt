package duit.server.application.common

import org.springframework.http.HttpStatus

enum class ErrorCode(
    val message: String,
    val httpStatus: HttpStatus
) {
    // 공통 에러
    INTERNAL_SERVER_ERROR("서버 내부 오류가 발생했습니다", HttpStatus.INTERNAL_SERVER_ERROR),
    INVALID_REQUEST("잘못된 요청입니다", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED("인증이 필요합니다", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("접근 권한이 없습니다", HttpStatus.FORBIDDEN),
    NOT_FOUND("요청한 리소스를 찾을 수 없습니다", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED("지원하지 않는 HTTP 메서드입니다", HttpStatus.METHOD_NOT_ALLOWED),
    NOT_ACCEPTABLE("요청한 형식으로는 줄 수 없습니다", HttpStatus.NOT_ACCEPTABLE),
    UNSUPPORTED_MEDIA_TYPE("보낸 내용의 형식을 지원하지 않습니다", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    CONFLICT("리소스 충돌이 발생했습니다", HttpStatus.CONFLICT),
    VALIDATION_FAILED("입력값 검증에 실패했습니다", HttpStatus.BAD_REQUEST),
    PAYLOAD_TOO_LARGE("보낸 내용이 너무 큽니다", HttpStatus.PAYLOAD_TOO_LARGE),
    TOO_MANY_ATTEMPTS("여러 번 틀려서 잠시 쉬어요. 조금 뒤에 다시 넣어 주세요.", HttpStatus.TOO_MANY_REQUESTS),
    FEATURE_NOT_READY("아직 준비하고 있어요. 조금만 기다려 주세요.", HttpStatus.SERVICE_UNAVAILABLE),

    // 로그인 (앱은 이 둘일 때만 다시 로그인해 달라고 한다. 5xx 나 응답 없음은 로그인이 끝난 것이 아니다)
    LOGIN_EXPIRED("로그인이 끝났어요. 다시 로그인해 주세요.", HttpStatus.UNAUTHORIZED),
    DEVICE_SIGNED_OUT("이 기기는 로그아웃되었어요. 다시 로그인해 주세요.", HttpStatus.UNAUTHORIZED),

    // 잠근 일지 (앱은 코드를 보고 열쇠를 버리거나, 비밀번호를 다시 묻거나, 다시 받는다)
    DIARY_ALREADY_ON("다른 기기에서 이미 켰어요. 비밀번호를 넣으면 열려요.", HttpStatus.CONFLICT),
    DIARY_VAULT_CHANGED("다른 기기에서 일지를 끄거나 새로 시작했어요.", HttpStatus.CONFLICT),
    DIARY_LOCKED("이 기기의 일지가 잠겼어요. 비밀번호를 다시 넣어 주세요.", HttpStatus.CONFLICT),
    DIARY_KEYS_CHANGED("다른 기기에서 비밀번호나 복구 코드를 바꿨어요. 다시 시도해 주세요.", HttpStatus.CONFLICT),
    
    // Firebase 관련 에러
    INVALID_FIREBASE_TOKEN("유효하지 않은 Firebase 토큰입니다", HttpStatus.BAD_REQUEST),
    FIREBASE_VERIFICATION_FAILED("Firebase 토큰 검증에 실패했습니다", HttpStatus.INTERNAL_SERVER_ERROR),
    FIREBASE_USER_NOT_FOUND("Firebase 사용자를 찾을 수 없습니다", HttpStatus.NOT_FOUND),
    
    // 데이터베이스 관련 에러
    DATA_ACCESS_ERROR("데이터베이스 오류가 발생했습니다", HttpStatus.INTERNAL_SERVER_ERROR),
    DATA_INTEGRITY_VIOLATION("데이터 제약 조건 위반입니다", HttpStatus.CONFLICT),

    // 병동
    WARD_ALREADY_EXISTS("이미 있는 병동이에요. 새로 만드는 대신 들어가기를 요청해 주세요.", HttpStatus.CONFLICT),

    // 듀잇 플러스
    PLUS_LINKED_TO_OTHER("다른 듀잇 계정에서 쓰고 있는 구독이에요.", HttpStatus.CONFLICT),
    PLUS_STORE_UNAVAILABLE("스토어에 구독을 확인하지 못했어요. 잠시 뒤에 다시 시도해 주세요.", HttpStatus.SERVICE_UNAVAILABLE),

    // AI 비서 (사용자에게 그대로 보이는 말이라 부드럽게 쓴다. 비용·공급자 같은 내부 사정은 드러내지 않는다)
    ASSISTANT_UNAVAILABLE("앗.. 지금은 요청을 처리할 수 없어요. 잠시 후 다시 시도해 주세요.", HttpStatus.SERVICE_UNAVAILABLE),
    ASSISTANT_PAUSED("앗.. AI 비서가 잠시 쉬고 있어요. 조금 뒤에 다시 찾아 주세요.", HttpStatus.SERVICE_UNAVAILABLE),
    ASSISTANT_OVERLOADED("앗.. 지금 질문이 몰려 바로 답할 수 없어요. 잠시 후 다시 보내 주세요.", HttpStatus.SERVICE_UNAVAILABLE),
    ASSISTANT_DAILY_LIMIT("오늘 AI 비서와 나눌 수 있는 대화를 모두 썼어요. 내일 다시 만나요!", HttpStatus.TOO_MANY_REQUESTS),
    ASSISTANT_BUSY("앞의 질문에 아직 답하고 있어요. 답이 끝나면 다시 보내 주세요.", HttpStatus.CONFLICT),
}