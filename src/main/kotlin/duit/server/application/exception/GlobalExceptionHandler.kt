package duit.server.application.exception

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonMappingException
import duit.server.application.common.ErrorCode
import duit.server.domain.common.dto.ErrorResponse
import duit.server.domain.common.dto.FieldError
import duit.server.infrastructure.external.discord.DiscordService
import jakarta.persistence.EntityExistsException
import jakarta.persistence.EntityNotFoundException
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.beans.BeanInstantiationException
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataAccessException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.validation.BindException
import org.springframework.web.HttpMediaTypeNotAcceptableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.ServletRequestBindingException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import org.springframework.web.context.request.async.AsyncRequestTimeoutException
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.servlet.NoHandlerFoundException
import org.springframework.web.servlet.resource.NoResourceFoundException
import java.io.FileNotFoundException
import java.time.LocalDateTime

@RestControllerAdvice
class GlobalExceptionHandler(
    private val discordService: DiscordService,
    @Value("\${spring.profiles.active:default}")
    private val activeProfile: String
) {

    private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)
    
    /** 정해진 거절 (로그아웃한 기기, 한도, 점검). 서버 오류가 아니므로 알림을 보내지 않는다 */
    @ExceptionHandler(ApiException::class)
    fun handleApiException(
        ex: ApiException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.info("요청 거절: {} - {}", request.pathForLog, ex.errorCode.name)
        val builder = jsonError(ex.errorCode.httpStatus)
        ex.retryAfterSeconds?.let { builder.header("Retry-After", it.toString()) }
        return builder.body(
            ErrorResponse(
                code = ex.errorCode.name,
                message = ex.message ?: ex.errorCode.message,
                timestamp = LocalDateTime.now(),
                path = request.requestURI,
            )
        )
    }

    @ExceptionHandler(EntityNotFoundException::class)
    fun handleEntityNotFoundException(
        ex: EntityNotFoundException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.NOT_FOUND,
            message = ex.message,
            request = request,
            ex = ex
        )
    }
    
    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgumentException(
        ex: IllegalArgumentException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.INVALID_REQUEST,
            message = ex.message,
            request = request,
            ex = ex
        )
    }
    
    @ExceptionHandler(BeanInstantiationException::class)
    fun handleBeanInstantiationException(
        ex: BeanInstantiationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val cause = ex.cause
        if (cause is IllegalArgumentException) {
            return buildErrorResponse(
                errorCode = ErrorCode.INVALID_REQUEST,
                message = cause.message,
                request = request,
                ex = ex
            )
        }
        return buildErrorResponse(
            errorCode = ErrorCode.INTERNAL_SERVER_ERROR,
            message = null,
            request = request,
            ex = ex
        )
    }

    @ExceptionHandler(IllegalStateException::class, EntityExistsException::class)
    fun handleConflict(
        ex: RuntimeException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.CONFLICT,
            message = ex.message,
            request = request,
            ex = ex
        )
    }

    @ExceptionHandler(FileNotFoundException::class)
    fun handleFileNotFoundException(
        ex: FileNotFoundException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.NOT_FOUND,
            message = ex.message,
            request = request,
            ex = ex
        )
    }
    
    @ExceptionHandler(AuthenticationException::class)
    fun handleAuthenticationException(
        ex: AuthenticationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.UNAUTHORIZED,
            message = null,
            request = request,
            ex = ex
        )
    }
    
    @ExceptionHandler(AccessDeniedException::class)
    fun handleAccessDeniedException(
        ex: AccessDeniedException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.FORBIDDEN,
            message = null,
            request = request,
            ex = ex
        )
    }
    
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(
        ex: MethodArgumentNotValidException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = ex.bindingResult.fieldErrors.map(::describe) + ex.bindingResult.globalErrors.map { objectError ->
            // 클래스 단위 검증(@ValidDateRange 의 날짜 규칙 등)은 필드가 아니라 객체 오류로 들어온다. 빠뜨리면 거절 사유가 응답에 안 남는다
            FieldError(
                field = objectError.objectName,
                rejectedValue = null,
                message = objectError.defaultMessage ?: "Invalid value"
            )
        }
        
        val errorResponse = ErrorResponse(
            code = ErrorCode.VALIDATION_FAILED.name,
            message = ErrorCode.VALIDATION_FAILED.message,
            fieldErrors = fieldErrors,
            timestamp = LocalDateTime.now(),
            path = request.requestURI,
        )
        
        log.warn("Validation failed for request: {} - {}", request.pathForLog, reasonsOf(fieldErrors))
        return jsonError(HttpStatus.BAD_REQUEST).body(errorResponse)
    }
    
    @ExceptionHandler(BindException::class, ConstraintViolationException::class)
    fun handleBindingException(
        ex: Exception,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val fieldErrors = when (ex) {
            is BindException -> ex.fieldErrors.map(::describe)
            is ConstraintViolationException -> ex.constraintViolations.map { violation ->
                FieldError(
                    field = violation.propertyPath.toString(),
                    rejectedValue = violation.invalidValue,
                    message = violation.message
                )
            }
            else -> emptyList()
        }
        
        val errorResponse = ErrorResponse(
            code = ErrorCode.VALIDATION_FAILED.name,
            message = ErrorCode.VALIDATION_FAILED.message,
            fieldErrors = fieldErrors,
            timestamp = LocalDateTime.now(),
            path = request.requestURI,
        )
        
        log.warn("Binding failed for request: {} - {}", request.pathForLog, reasonsOf(fieldErrors))
        return jsonError(HttpStatus.BAD_REQUEST).body(errorResponse)
    }

    @ExceptionHandler(NoResourceFoundException::class)
    fun handleNoResourceFoundException(
        ex: NoResourceFoundException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.NOT_FOUND,
            message = "요청한 리소스를 찾을 수 없습니다",
            request = request,
            ex = ex
        )
    }

    @ExceptionHandler(
        HttpRequestMethodNotSupportedException::class,
        HttpMediaTypeNotAcceptableException::class,
        HttpMediaTypeNotSupportedException::class,
        NoHandlerFoundException::class,
        MethodArgumentTypeMismatchException::class,
        ServletRequestBindingException::class,
        MultipartException::class
    )
    fun handleHttpException(
        ex: Exception,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        val errorCode = when (ex) {
            is HttpRequestMethodNotSupportedException -> ErrorCode.METHOD_NOT_ALLOWED
            is HttpMediaTypeNotAcceptableException -> ErrorCode.NOT_ACCEPTABLE
            is HttpMediaTypeNotSupportedException -> ErrorCode.UNSUPPORTED_MEDIA_TYPE
            is NoHandlerFoundException -> ErrorCode.NOT_FOUND
            is MaxUploadSizeExceededException -> ErrorCode.PAYLOAD_TOO_LARGE
            else -> ErrorCode.INVALID_REQUEST
        }
        
        return buildErrorResponse(
            errorCode = errorCode,
            message = null,
            request = request,
            ex = ex
        )
    }
    
    /** 파라미터에 바로 붙인 검증에 걸렸다 */
    @ExceptionHandler(HandlerMethodValidationException::class)
    fun handleParameterValidation(
        ex: HandlerMethodValidationException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        return buildErrorResponse(
            errorCode = ErrorCode.VALIDATION_FAILED,
            message = ex.allErrors.firstOrNull()?.defaultMessage,
            request = request,
            ex = ex
        )
    }

    /** 본문을 읽는 동안 낸 정해진 거절 (크기 한도) 은 JSON 오류에 싸여 온다 */
    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadableBody(
        ex: HttpMessageNotReadableException,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> =
        (ex.mostSpecificCause as? ApiException)?.let { handleApiException(it, request) } ?: handleHttpException(ex, request)

    @ExceptionHandler(DataAccessException::class, DataIntegrityViolationException::class)
    fun handleDataAccessException(
        ex: Exception,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        log.error("Database error occurred: ", ex)
        
        val errorCode = if (ex is DataIntegrityViolationException) {
            ErrorCode.DATA_INTEGRITY_VIOLATION
        } else {
            ErrorCode.DATA_ACCESS_ERROR
        }
        
        return buildErrorResponse(
            errorCode = errorCode,
            message = null,
            request = request,
            ex = ex
        )
    }
    
    /** SSE 를 받던 앱이 연결을 끊었거나, 정해 둔 시간이 지나 닫았다. 서버 오류가 아니고 받을 쪽도 없으니 알림도 응답도 보내지 않는다 */
    @ExceptionHandler(AsyncRequestNotUsableException::class, AsyncRequestTimeoutException::class)
    fun handleClosedStream(ex: Exception, request: HttpServletRequest) {
        log.debug("비동기 응답이 닫혔습니다: {} - {}", request.pathForLog, ex.message)
    }

    @ExceptionHandler(Exception::class)
    fun handleGenericException(
        ex: Exception,
        request: HttpServletRequest
    ): ResponseEntity<ErrorResponse> {
        // 스프링이 요청이 잘못됐다고 정해 둔 것이다. 서버 오류로 답하면 누구나 잘못된 요청으로 운영 알림을 울릴 수 있다
        if ((ex as? org.springframework.web.ErrorResponse)?.statusCode?.is4xxClientError == true) return handleHttpException(ex, request)

        log.error("Unexpected error occurred: ", ex)
        
        return buildErrorResponse(
            errorCode = ErrorCode.INTERNAL_SERVER_ERROR,
            message = null,
            request = request,
            ex = ex
        )
    }
    
    // 오류는 늘 JSON 이다. 형식을 정하지 않으면 사진이나 SSE 를 받겠다는 요청(Accept)에 맞추다가 본문이 빠진다
    private fun jsonError(status: HttpStatus): ResponseEntity.BodyBuilder =
        ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)

    // 주소에 든 긴 값(초대 번호, 사진의 해시, 푸시 토큰)은 로그에 남기지 않는다. 파일 이름은 확장자의 점이 있어 그대로 남는다
    private val HttpServletRequest.pathForLog: String
        get() = requestURI.replace(LONG_PATH_VALUE, "***")

    // 값의 형식을 바꾸다 실패한 까닭에는 서버의 클래스 이름과 보낸 값이 들어 있다
    private fun describe(error: org.springframework.validation.FieldError) = FieldError(
        field = error.field,
        rejectedValue = error.rejectedValue,
        message = if (error.isBindingFailure) "값의 형식이 올바르지 않습니다" else error.defaultMessage ?: "Invalid value"
    )

    // 거절한 까닭만 로그에 남긴다. 예외 메시지에는 사용자가 보낸 글(메모, 이름)이 섞여 있다
    private fun reasonsOf(fieldErrors: List<FieldError>): String = fieldErrors.joinToString { "${it.field}: ${it.message}" }

    private fun reasonOf(ex: Exception): String? = when (val cause = ex.cause) {
        is JsonMappingException -> "${cause.javaClass.simpleName} ${cause.path.joinToString(".") { it.fieldName ?: "[${it.index}]" }}"
        is JsonProcessingException -> cause.javaClass.simpleName
        else -> ex.message
    }

    private fun buildErrorResponse(
        errorCode: ErrorCode,
        message: String?,
        request: HttpServletRequest,
        ex: Exception
    ): ResponseEntity<ErrorResponse> {
        val errorResponse = ErrorResponse(
            code = errorCode.name,
            message = message ?: errorCode.message,
            fieldErrors = emptyList(),
            timestamp = LocalDateTime.now(),
            path = request.requestURI,
        )
        
        when (errorCode.httpStatus.value()) {
            404 -> log.info("Not found: {}", request.pathForLog)
            401, 403 -> log.info("Access denied: {} - {}", request.pathForLog, errorCode.name)
            in 400..499 -> log.warn("Client error: {} - {}", request.pathForLog, reasonOf(ex))
            in 500..599 -> {
                log.error("Server error: {} - {}", request.pathForLog, ex.message, ex)

                // Discord 알림 전송 (prod 프로필에서만)
                if (activeProfile == "prod") {
                    discordService.sendServerErrorNotification(
                        errorCode = errorCode.name,
                        message = errorResponse.message,
                        path = request.pathForLog,
                        timestamp = errorResponse.timestamp,
                        exception = ex
                    )
                }
            }
        }

        return jsonError(errorCode.httpStatus).body(errorResponse)
    }

    companion object {
        // API 이름은 소문자와 - 로만 짓는다. 길어도 대문자나 숫자가 없으면 이름이다
        private val LONG_PATH_VALUE = Regex("(?<=/)(?=[^/]*[A-Z0-9])[A-Za-z0-9_:%-]{20,}(?=/|$)")
    }
}
