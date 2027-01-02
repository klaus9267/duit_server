package duit.server.application.config

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.filter.OncePerRequestFilter
import org.springframework.web.util.ContentCachingRequestWrapper

/** 주소마다 받는 본문의 크기. 본문은 통째로 메모리에 올려 읽으므로, 큰 본문 몇 개가 서버의 메모리를 다 쓰지 않게 한다 */
@Configuration
class RequestBodyLimitConfig {

    /** 아래에서 더 크게 정한 주소와, 따로 한도가 있는 파일 올리기(spring.servlet.multipart)는 뺀다 */
    @Bean
    fun defaultBodyLimit(): FilterRegistrationBean<RequestBodyLimitFilter> =
        FilterRegistrationBean(
            RequestBodyLimitFilter(DEFAULT_MAX_BYTES) { request ->
                LARGER_BODY_PATHS.any { request.requestURI.startsWith(it) } || request.contentType.orEmpty().startsWith("multipart/", ignoreCase = true)
            }
        ).apply { addUrlPatterns("/api/*") }

    @Bean
    fun syncBodyLimit(): FilterRegistrationBean<RequestBodyLimitFilter> =
        FilterRegistrationBean(RequestBodyLimitFilter(SYNC_MAX_BYTES)).apply { addUrlPatterns("/api/v1/sync") }

    @Bean
    fun diaryBodyLimit(): FilterRegistrationBean<RequestBodyLimitFilter> =
        FilterRegistrationBean(RequestBodyLimitFilter(DIARY_MAX_BYTES)).apply { addUrlPatterns("/api/v1/diary/*") }

    @Bean
    fun webhookBodyLimit(): FilterRegistrationBean<RequestBodyLimitFilter> =
        FilterRegistrationBean(RequestBodyLimitFilter(WEBHOOK_MAX_BYTES)).apply { addUrlPatterns("/api/v1/webhooks/*") }

    companion object {
        const val DEFAULT_MAX_BYTES = 1024 * 1024
        private val LARGER_BODY_PATHS = listOf("/api/v1/sync", "/api/v1/diary/")

        /** 한 번에 보낼 수 있는 1,000건이 가장 길 때보다 넉넉하다 */
        const val SYNC_MAX_BYTES = 2 * 1024 * 1024

        /** 보통 길이의 일지 100장은 다 들어간다. 아주 긴 장이 많으면 앱이 나눠 보낸다 */
        const val DIARY_MAX_BYTES = 4 * 1024 * 1024

        /** 스토어의 알림은 20KB 쯤이다 */
        const val WEBHOOK_MAX_BYTES = 64 * 1024
    }
}

/** 본문을 [maxBytes] 까지만 읽는다. 길이를 알리지 않고 나눠 보내는 요청도 읽다가 멈춘다 */
class RequestBodyLimitFilter(
    private val maxBytes: Int,
    private val skips: (HttpServletRequest) -> Boolean = { false },
) : OncePerRequestFilter() {

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = skips(request)

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, filterChain: FilterChain) =
        filterChain.doFilter(LimitedRequest(request), response)

    private inner class LimitedRequest(request: HttpServletRequest) : ContentCachingRequestWrapper(request, maxBytes) {
        override fun handleContentOverflow(contentCacheLimit: Int) = throw ApiException(ErrorCode.PAYLOAD_TOO_LARGE)
    }
}
