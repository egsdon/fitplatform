package io.fitplatform.data.api

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ApiProblem
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import io.fitplatform.data.auth.SessionManager
import io.fitplatform.data.auth.StoredTokens
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProviders
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json

/** A non-2xx response, with the server's problem details when it sent them. */
class ApiCallException(val status: Int, val problem: ApiProblem?) :
    RuntimeException("HTTP $status ${problem?.code ?: ""} ${problem?.detail ?: problem?.title ?: ""}")

data class ApiConfig(val baseUrl: String, val logging: Boolean = false)

/** Typed client for the backend's /api/v1. All credentials stay in [SessionManager]. */
class FitApi(engine: HttpClientEngine, config: ApiConfig, private val session: SessionManager) {

    val client: HttpClient = HttpClient(engine) { configure(config) }

    private fun HttpClientConfig<*>.configure(config: ApiConfig) {
        expectSuccess = false
        install(ContentNegotiation) { json(ContractsJson) }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
        }
        if (config.logging) {
            install(Logging) { level = LogLevel.INFO } // never BODY/HEADERS: they contain tokens
        }
        defaultRequest {
            url(config.baseUrl)
            contentType(ContentType.Application.Json)
        }
        install(Auth) {
            bearer {
                loadTokens { session.tokens()?.let { BearerTokens(it.accessToken, it.refreshToken) } }
                refreshTokens { refresh(oldTokens?.refreshToken) }
                // Auth endpoints never carry the access token.
                sendWithoutRequest { !it.url.encodedPath.startsWith("${ApiPaths.BASE}/auth/") }
            }
        }
    }

    /**
     * Called by Ktor after a 401. Uses a one-time refresh token; if the server rejects it, the
     * session is over (expired, revoked, or the token family was revoked after a replay).
     */
    private suspend fun io.ktor.client.plugins.auth.providers.RefreshTokensParams.refresh(refreshToken: String?): BearerTokens? {
        val token = refreshToken ?: session.tokens()?.refreshToken ?: return null
        val response = try {
            client.post(ApiPaths.AUTH_REFRESH) {
                markAsRefreshTokenRequest()
                setBody(RefreshRequest(token))
            }
        } catch (e: Exception) {
            return null // offline: keep the session, the original call fails with a network error
        }
        return when {
            response.status.isSuccess() -> {
                val t = response.body<TokenResponse>()
                session.tokensRefreshed(StoredTokens(t.userId, t.accessToken, t.refreshToken))
                BearerTokens(t.accessToken, t.refreshToken)
            }
            response.status == HttpStatusCode.Unauthorized -> {
                session.signedOut()
                null
            }
            else -> null
        }
    }

    /** Forget cached bearer tokens after signing in or out, so the next call reloads them. */
    fun resetAuthCache() {
        client.authProviders.filterIsInstance<BearerAuthProvider>().forEach { it.clearToken() }
    }

    suspend fun register(req: RegisterRequest): TokenResponse =
        client.post(ApiPaths.AUTH_REGISTER) { setBody(req) }.bodyOrThrow()

    suspend fun login(req: LoginRequest): TokenResponse =
        client.post(ApiPaths.AUTH_LOGIN) { setBody(req) }.bodyOrThrow()

    suspend fun logout(refreshToken: String) {
        client.post(ApiPaths.AUTH_LOGOUT) { setBody(LogoutRequest(refreshToken)) }.ensureSuccess()
    }

    suspend fun getProfile(): ProfileDto = client.get(ApiPaths.ME_PROFILE).bodyOrThrow()

    suspend fun putProfile(req: UpdateProfileRequest, expectedVersion: Long): ProfileDto =
        client.put(ApiPaths.ME_PROFILE) {
            header(ApiPaths.HEADER_IF_MATCH, "\"$expectedVersion\"")
            setBody(req)
        }.bodyOrThrow()

    private suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T {
        ensureSuccess()
        return body()
    }

    private suspend fun HttpResponse.ensureSuccess() {
        if (status.isSuccess()) return
        val problem = runCatching {
            ContractsJson.decodeFromString(ApiProblem.serializer(), bodyAsText())
        }.getOrNull()
        throw ApiCallException(status.value, problem)
    }
}
