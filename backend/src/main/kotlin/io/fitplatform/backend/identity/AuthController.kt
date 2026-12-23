package io.fitplatform.backend.identity

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.LogoutRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class AuthController(private val auth: AuthService) {

    @PostMapping(ApiPaths.AUTH_REGISTER)
    @ResponseStatus(HttpStatus.CREATED)
    fun register(@RequestBody req: RegisterRequest): TokenResponse = auth.register(req)

    @PostMapping(ApiPaths.AUTH_LOGIN)
    fun login(@RequestBody req: LoginRequest): TokenResponse = auth.login(req)

    @PostMapping(ApiPaths.AUTH_FORGOT_PASSWORD)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun forgotPassword(@RequestBody req: ForgotPasswordRequest) = auth.forgotPassword(req)

    @PostMapping(ApiPaths.AUTH_RESET_PASSWORD)
    fun resetPassword(@RequestBody req: ResetPasswordRequest): TokenResponse = auth.resetPassword(req)

    @PostMapping(ApiPaths.AUTH_REFRESH)
    fun refresh(@RequestBody req: RefreshRequest): TokenResponse = auth.refresh(req.refreshToken)

    @PostMapping(ApiPaths.AUTH_LOGOUT)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@RequestBody req: LogoutRequest) = auth.logout(req.refreshToken, req.pushToken)
}
