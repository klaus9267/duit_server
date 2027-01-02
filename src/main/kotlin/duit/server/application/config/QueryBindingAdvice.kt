package duit.server.application.config

import duit.server.application.common.ErrorCode
import jakarta.servlet.http.HttpServletRequest
import org.springframework.web.bind.WebDataBinder
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.InitBinder

/**
 * 주소의 질의를 파라미터 클래스에 담는 방법. 생성자에 적은 이름만 담는다.
 *
 * 스프링은 `page[0]`, `types[300]`, `page.x` 처럼 안쪽을 가리키는 이름도 채우려다 예외를 내, 누구나 주소만 바꿔 서버 오류를 낼 수 있다.
 * 목록은 `types=A&types=B` 로 받는다
 */
@ControllerAdvice
class QueryBindingAdvice {

    @InitBinder
    fun bindDeclaredNamesOnly(binder: WebDataBinder, request: HttpServletRequest) {
        binder.isDeclarativeBinding = true
        require(request.parameterNames.asSequence().none { '[' in it && !LIST_NAME.matches(it) }) { ErrorCode.INVALID_REQUEST.message }
    }

    companion object {
        /** `types[]` 와 `types[0]` 으로 보내는 도구도 있다 */
        private val LIST_NAME = Regex("""[^\[\]]+\[\d{0,2}]""")
    }
}
