package duit.server.application.config

import duit.server.application.security.ClientIpResolver
import duit.server.application.security.JwtAuthenticationEntryPoint
import duit.server.application.security.JwtAuthenticationFilter
import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.config.observation.SecurityObservationSettings
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter
import org.springframework.security.web.header.writers.StaticHeadersWriter
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

@Configuration
@EnableWebSecurity
class SecurityConfig(
    private val jwtAuthenticationFilter: JwtAuthenticationFilter,
    private val jwtAuthenticationEntryPoint: JwtAuthenticationEntryPoint,
    private val clientIpResolver: ClientIpResolver,
) {

    @Bean
    fun passwordEncoder(): PasswordEncoder {
        return BCryptPasswordEncoder()
    }

    /**
     * Spring Security 의 필터·인증·인가 관측을 끈다. 켜 두면 보안 필터마다 Observation 을 만들어 요청 스레드 CPU 의 ~7% 를 쓴다.
     * 이 메트릭(spring_security_*)을 쓰는 대시보드는 없고, HTTP 요청 메트릭(http_server_requests)은 그대로 남는다 (performance D-019)
     */
    @Bean
    fun securityObservationSettings(): SecurityObservationSettings = SecurityObservationSettings.noObservations()

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        return http
            .httpBasic { it.disable() }
            .csrf { it.disable() }
            .cors { it.configurationSource(corsConfigurationSource()) }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { auth ->
                auth
                    // SSE(AI 비서) 응답이 끝날 때의 비동기 재진입. 원래 요청에서 이미 인증·인가를 마쳤다
                    .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                    // 공개 경로 - 인증 불필요
                    .requestMatchers(
                        "/h2-console/**",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/swagger-resources/**",
                        "/actuator/health/**",
                        "/api/v1/users/check-nickname",
                        "/api/v1/webhooks/**",
                        "/api/v1/dummy/**",
                        "/api/v2/events/count",
                        "/api/v1/views/**",
                        // 캘린더 앱에 따라 받아 가기 전에 HEAD 로 먼저 확인한다
                        "/api/v1/calendar-feed/{token}/duit.ics",
                        "/uploads/**",
                    ).permitAll()
                    // 지표는 모니터링이 도커 내부망에서 바로 가져간다. 프록시를 거쳐 들어온(인터넷) 요청에는 주지 않는다
                    .requestMatchers("/actuator/prometheus")
                    .access { _, context -> AuthorizationDecision(clientIpResolver.isFromInside(context.request)) }
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/auth/social",
                        "/api/v2/auth/social",
                        "/api/v1/auth/token",
                        "/api/v1/auth/id-token",
                        "/api/v1/events",
                        "/api/v1/admin/auth/login",
                        "/api/v1/admin/auth/login/verify",
                        "/api/v1/friend-links/open/{token}/days-off",
                        "/api/v1/wards/find",
                    ).permitAll()
                    // 회사 북마크 목록은 인증 필요 — `{companyId}` 와일드카드보다 먼저 평가되어야 함
                    .requestMatchers(HttpMethod.GET, "/api/v1/companies/bookmarked")
                    .authenticated()
                    // 달력은 bookmarked=true 일 때만 로그인이 필요해 서비스가 401 을 낸다
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/v1/events",
                        "/",
                        "/api/v1/events/calendar",
                        "/api/v1/event-types",
                        "/api/v2/events",
                        "/api/v2/events/{eventId}",
                        "/api/v1/hosts",
                        "/api/v1/job-postings",
                        "/api/v1/job-postings/count",
                        "/api/v1/job-postings/calendar",
                        "/api/v1/job-postings/{jobPostingId}",
                        "/api/v1/companies",
                        "/api/v1/companies/{companyId}",
                        "/api/v1/volunteers",
                        "/api/v1/volunteers/{programId}",
                        "/api/v1/volunteers/organizations",
                        "/api/v1/volunteers/organizations/{organizationId}",
                        "/api/v1/holidays",
                        "/api/v1/friend-links/open/{token}",
                        "/api/v1/friend-rooms/open/{token}",
                        "/api/v1/wards/open/{token}",
                        "/api/v1/duty-link/open/{token}",
                        "/api/v1/plus/plans",
                    ).permitAll()

                    // CORS preflight 요청 (OPTIONS) 허용
                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                    // 나머지 모든 요청은 인증 필요
                    .anyRequest().authenticated()
            }
            .headers { headers ->
                headers.frameOptions { it.sameOrigin() } // h2
                // 올린 파일은 이미지로만 쓴다. 주소로 바로 열어도 문서로 동작하지 않게 한다
                headers.addHeaderWriter(
                    DelegatingRequestMatcherHeaderWriter(
                        PathPatternRequestMatcher.withDefaults().matcher("/uploads/**"),
                        StaticHeadersWriter("Content-Security-Policy", "default-src 'none'; sandbox"),
                    )
                )
            }
            // JWT 인증 실패 시 처리
            .exceptionHandling { exceptions ->
                exceptions.authenticationEntryPoint(jwtAuthenticationEntryPoint)
            }
            // JWT 필터 추가
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter::class.java)
            .build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val configuration = CorsConfiguration()
        configuration.allowedOriginPatterns = listOf(
            "http://localhost:*",
            "https://duit-admin.vercel.app",
            "https://klaus9267.duckdns.org",
            "https://api.dutyit.net",
            "https://dutyit.net",
            "https://www.dutyit.net",
            "https://dutyit.apps.tossmini.com",
            "https://dutyit.private-apps.tossmini.com",
            "https://dutyit.web.tossmini.com",
            "https://dutyit.private-web.tossmini.com",
        )
        configuration.allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        configuration.allowedHeaders = listOf("*")
        configuration.allowCredentials = true
        configuration.exposedHeaders = listOf("X-Trace-Id")

        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", configuration)
        return source
    }
}
