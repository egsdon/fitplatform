package io.fitplatform.contracts.api.auth

import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String,
    /** IANA zone of the device at sign-up, e.g. `Europe/Rome`. */
    val timezone: String,
    /** A code from a friend: makes you friends, and lets you in where sign-up is closed. */
    val inviteCode: String? = null,
    /** The code emailed after sending this without one, where the server confirms emails. */
    val emailCode: String? = null,
    /** To sign in with and to be found by; older apps send none. */
    val username: String? = null,
)

@Serializable
data class ForgotPasswordRequest(
    val email: String,
    /** [TokenResponse.deviceKey] of the last sign-in here. */
    val deviceKey: String? = null,
)

@Serializable
data class ResetPasswordRequest(
    val email: String,
    /** From the email that [ForgotPasswordRequest] sent. */
    val code: String,
    val newPassword: String,
)

@Serializable
data class LoginRequest(
    /** Or the username. */
    val email: String,
    val password: String,
    /** [TokenResponse.deviceKey] of the last sign-in here. */
    val deviceKey: String? = null,
)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class LogoutRequest(
    val refreshToken: String,
    /** This phone's push address (`PushDeviceDto.token`), if it registered one: it stops getting pushes. */
    val pushToken: String? = null,
)

@Serializable
data class TokenResponse(
    val userId: String,
    val accessToken: String,
    val accessTokenExpiresInSeconds: Long,
    val refreshToken: String,
    val refreshTokenExpiresInSeconds: Long,
    /** Shows later that this account signed in on this phone before: then strangers' wrong passwords don't keep it out. The phone keeps it when signing out. */
    val deviceKey: String? = null,
)
