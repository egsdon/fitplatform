package io.fitplatform.backend.config

import com.nimbusds.jose.jwk.source.ImmutableSecret
import com.nimbusds.jose.proc.SecurityContext
import io.fitplatform.backend.admin.AdminPaths
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.writeProblem
import io.fitplatform.backend.idempotency.IdempotencyFilter
import io.fitplatform.backend.idempotency.IdempotencyRepository
import io.fitplatform.backend.identity.AccountLimitFilter
import io.fitplatform.backend.identity.Admins
import io.fitplatform.backend.identity.AuthLimitFilter
import io.fitplatform.backend.identity.ShutOut
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.error.ErrorCodes
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.authorization.AuthorizationDecision
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler
import java.time.Clock
import java.time.Duration
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter
import org.springframework.security.web.util.matcher.AnyRequestMatcher

@ConfigurationProperties("fitplatform.security")
data class SecurityProperties(
    /** Base64-encoded HMAC key, at least 32 bytes. Required; there is no production default. */
    val jwtSecret: String = "",
    val issuer: String = "fitplatform",
    val accessTokenTtl: Duration = Duration.ofMinutes(15),
    val refreshTokenTtl: Duration = Duration.ofDays(60),
    /** Base64 of 32 random bytes: encrypts tokens from other services (Garmin) at rest. Required once Garmin is set up. */
    val tokenEncryptionKey: String = "",
    /**
     * Who may create an account without an invite code: these emails only, unless [openSignUp]. Empty, anyone may: for development and tests. A server on the
     * internet that only its owner uses lists the owner's email, so strangers without an invite code can't sign up and upload.
     */
    val allowedEmails: List<String> = emptyList(),
    /** Who may use the admin panel, besides those given the role there. The owner, unless set. */
    val adminEmails: List<String> = emptyList(),
    /** Anyone may create an account, once emails can be confirmed; see SignUpRule. */
    val openSignUp: Boolean = false,
)

@Configuration
class SecurityConfig(private val props: SecurityProperties) {

    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun jwtKey(): SecretKey {
        check(props.jwtSecret.isNotBlank()) {
            "fitplatform.security.jwt-secret (env JWT_SECRET) is not set. " +
                "Generate one with: openssl rand -base64 48"
        }
        val bytes = Base64.getDecoder().decode(props.jwtSecret)
        check(bytes.size >= 32) { "fitplatform.security.jwt-secret must decode to at least 32 bytes" }
        return SecretKeySpec(bytes, "HmacSHA256")
    }

    @Bean
    fun jwtEncoder(key: SecretKey): JwtEncoder = NimbusJwtEncoder(ImmutableSecret<SecurityContext>(key))

    @Bean
    fun jwtDecoder(key: SecretKey, shutOut: ShutOut): JwtDecoder =
        NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build().apply {
            setJwtValidator(DelegatingOAuth2TokenValidator(JwtValidators.createDefaultWithIssuer(props.issuer), shutOut))
        }

    @Bean
    fun passwordEncoder(): PasswordEncoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()

    @Bean
    fun securityFilterChain(http: HttpSecurity, idempotency: IdempotencyRepository, clock: Clock, admins: Admins): SecurityFilterChain {
        val unauthenticated = AuthenticationEntryPoint { _, response, _ ->
            response.writeProblem(
                ApiProblem(title = "Authentication required", status = 401, code = ErrorCodes.UNAUTHENTICATED),
            )
        }
        val forbidden = AccessDeniedHandler { _, response, _ ->
            response.writeProblem(ApiProblem(title = "Forbidden", status = 403, code = ErrorCodes.FORBIDDEN))
        }
        http
            // Stateless bearer-token API: no cookies, so CSRF protection does not apply.
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.requestMatchers(*PUBLIC_PATHS).permitAll()
                    // One gate for all of it, so that no operation there can be forgotten.
                    .requestMatchers("${AdminPaths.BASE}/**").access { who, _ -> AuthorizationDecision((who.get()?.principal as? Jwt)?.userId()?.let(admins::has) == true) }
                    .anyRequest().authenticated()
            }
            .oauth2ResourceServer {
                it.jwt { }
                it.authenticationEntryPoint(unauthenticated)
                it.accessDeniedHandler(forbidden)
            }
            .headers {
                // Also behind the proxy, where the request itself comes in without TLS.
                it.httpStrictTransportSecurity { h -> h.requestMatcher(AnyRequestMatcher.INSTANCE).maxAgeInSeconds(31_536_000).includeSubDomains(false) }
                // For the pages this server has: they load nothing from elsewhere, and nobody can put them in a frame.
                it.contentSecurityPolicy { p -> p.policyDirectives("default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'") }
                it.referrerPolicy { p -> p.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER) }
            }
            .exceptionHandling {
                it.authenticationEntryPoint(unauthenticated)
                it.accessDeniedHandler(forbidden)
            }
            .addFilterBefore(AuthLimitFilter(clock), BearerTokenAuthenticationFilter::class.java)
            .addFilterAfter(AccountLimitFilter(clock), BearerTokenAuthenticationFilter::class.java)
            .addFilterAfter(IdempotencyFilter(idempotency, clock), BearerTokenAuthenticationFilter::class.java)
        return http.build()
    }

    companion object {
        /** Reachable without a token. Everything else needs a valid access token. The OpenAPI document reads this too. */
        val PUBLIC_PATHS = arrayOf("${ApiPaths.BASE}/auth/**", ApiPaths.GARMIN_CALLBACK, "${ApiPaths.MAP}/**", "/legal/**", "/invite/**", "/watch/**", AdminPaths.PAGE, "${AdminPaths.PAGE}/**", "/actuator/health", "/error")
    }
}
