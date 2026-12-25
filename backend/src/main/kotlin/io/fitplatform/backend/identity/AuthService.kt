package io.fitplatform.backend.identity

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.sha256
import io.fitplatform.backend.config.SecurityProperties
import io.fitplatform.backend.friends.Invites
import io.fitplatform.backend.mail.Mailer
import io.fitplatform.backend.profile.ProfileRepository
import io.fitplatform.backend.push.PushDeviceRepository
import io.fitplatform.backend.safety.Decent
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.auth.ForgotPasswordRequest
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RegisterRequest
import io.fitplatform.contracts.api.auth.ResetPasswordRequest
import io.fitplatform.contracts.api.auth.TokenResponse
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.validation.Validation
import org.slf4j.LoggerFactory
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpStatus
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import java.util.UUID
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinDuration
import kotlin.time.toKotlinInstant

@Service
class AuthService(
    private val users: UserRepository,
    private val refreshTokens: RefreshTokenRepository,
    private val profiles: ProfileRepository,
    private val pushDevices: PushDeviceRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtEncoder: JwtEncoder,
    private val props: SecurityProperties,
    private val invites: Invites,
    private val signUp: SignUpRule,
    private val mailer: Mailer,
    private val codes: EmailCodes,
    private val tx: TransactionTemplate,
    private val clock: Clock,
    private val guesses: Guesses,
    private val shutOut: ShutOut,
    private val devices: DeviceKeys,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val random = SecureRandom()

    /** Hash compared against when the email is unknown, so both paths cost the same time. */
    private val dummyHash: String by lazy { passwordEncoder.encode("timing-equalizer-not-a-password")!! }

    private fun now(): Instant = clock.instant().toKotlinInstant()

    /**
     * Where this server can send email, an account needs its address confirmed first: without [RegisterRequest.emailCode]
     * a code goes out and the answer is `EMAIL_CODE_NEEDED`. So there are no accounts on someone else's address.
     */
    fun register(req: RegisterRequest): TokenResponse {
        val errors = Validation.register(req)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        Decent.check(req.displayName, "displayName")
        val username = req.username?.let(Validation::normalizeUsername)?.also { Decent.check(it, "username") }
        val email = Validation.normalizeEmail(req.email)
        val code = req.inviteCode?.takeIf { it.isNotBlank() }
        if (!signUp.lets(email)) {
            if (code == null) throw registrationClosed()
            if (!invites.letsIn(code)) throw invites.invalid("inviteCode")
        }
        val taken = users.existsByEmail(email)
        // Without emails there is no other way to say it. With them, only the address's owner reads that it has an account.
        if (taken && !mailer.on) throw emailTaken()
        if (username != null && users.usernameTaken(username)) throw usernameTaken()
        if (mailer.on) confirm(email, req.emailCode?.takeIf { it.isNotBlank() }, taken)
        return tx.execute { create(req, email, username, code) }!!
    }

    /** Returns only when [code] shows that [email] is theirs. */
    private fun confirm(email: String, code: String?, taken: Boolean) {
        if (code != null) {
            if (!codes.check(email, CodePurpose.SIGN_UP, code)) throw wrongCode("emailCode")
            return
        }
        when (codes.send(email, CodePurpose.SIGN_UP, taken = taken)) {
            CodeSent.SENT, CodeSent.WAIT -> throw ApiException(HttpStatus.FORBIDDEN, ErrorCodes.EMAIL_CODE_NEEDED, "Enter the code we emailed you")
            CodeSent.TOO_MANY -> throw ApiException(
                HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED, "Too many codes", "Enough codes for today. Try again tomorrow.",
            )
            CodeSent.FAILED -> throw ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.EMAIL_NOT_SENT, "The email couldn't be sent")
        }
    }

    private fun create(req: RegisterRequest, email: String, username: String?, code: String?): TokenResponse {
        if (mailer.on && !codes.use(email, CodePurpose.SIGN_UP)) throw wrongCode("emailCode")
        val userId = Uuid7.next()
        val now = now()
        try {
            users.insert(userId, email, username, passwordEncoder.encode(req.password)!!, now)
        } catch (e: DuplicateKeyException) {
            // Lost a race with a concurrent registration.
            throw if (e.message.orEmpty().contains(UserRepository.USERNAME_INDEX)) usernameTaken() else emailTaken()
        }
        profiles.insertDefault(userId, req.displayName.trim(), req.timezone, now)
        if (code != null) invites.use(code, userId, "inviteCode")
        return issueTokens(userId, familyId = Uuid7.next(), now)
    }

    @Transactional
    fun login(req: LoginRequest): TokenResponse {
        val errors = Validation.login(req)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        val who = Validation.normalizeEmail(req.email)
        val user = if ('@' in who) users.findByEmail(who) else users.findByUsername(who)
        // A phone the account was on before counts for itself: strangers' guesses don't keep it out. The others count
        // together, by what was typed: whoever knows only the username can't lock the email out.
        val counted = user?.let { devices.phone(it.id, req.deviceKey) } ?: who
        guesses.mayTry(counted)
        val passwordOk = passwordEncoder.matches(req.password, user?.passwordHash ?: dummyHash)
        if (user == null || !passwordOk || user.status != "ACTIVE") {
            guesses.wrong(counted)
            throw invalidCredentials()
        }
        guesses.right(counted)
        return issueTokens(user.id, familyId = Uuid7.next(), now())
    }

    /** Emails a code to [email] if it has an account. The answer is the same, and as fast, when it hasn't. */
    fun forgotPassword(req: ForgotPasswordRequest) {
        val errors = Validation.email(req.email)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        if (!mailer.on) throw mailOff()
        val email = Validation.normalizeEmail(req.email)
        Thread.startVirtualThread {
            try {
                val user = users.findByEmail(email)?.takeIf { it.status == "ACTIVE" } ?: return@startVirtualThread
                // Strangers can use up a day's codes; the owner's phone has as many again.
                val most = if (devices.phone(user.id, req.deviceKey) != null) 2 * EmailCodes.A_DAY else EmailCodes.A_DAY
                codes.send(email, CodePurpose.PASSWORD, most)
            } catch (e: Exception) {
                log.error("A password code couldn't be sent", e)
            }
        }
    }

    /** Sets a new password with the emailed code, ends every sign-in there was, and signs in here. */
    fun resetPassword(req: ResetPasswordRequest): TokenResponse {
        val errors = Validation.resetPassword(req)
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        if (!mailer.on) throw mailOff()
        val email = Validation.normalizeEmail(req.email)
        if (!codes.check(email, CodePurpose.PASSWORD, req.code)) throw wrongCode("code")
        return tx.execute {
            val user = users.findByEmail(email)?.takeIf { it.status == "ACTIVE" }
            if (user == null || !codes.use(email, CodePurpose.PASSWORD)) throw wrongCode("code")
            val now = now()
            users.savePassword(user.id, passwordEncoder.encode(req.newPassword)!!, now)
            val ended = end(user.id, null, now)
            log.info("Password reset for user {}; {} sign-ins ended", user.id, ended)
            issueTokens(user.id, familyId = Uuid7.next(), now)
        }!!
    }

    /**
     * Refresh-token rotation with reuse detection: each refresh token works once. Presenting an
     * already-used token means it was stolen or replayed, so the whole token family is revoked.
     */
    @Transactional(noRollbackFor = [ApiException::class])
    fun refresh(refreshToken: String): TokenResponse {
        val now = now()
        val row = refreshTokens.findByHash(hash(refreshToken)) ?: throw invalidRefresh()
        if (row.revokedAt != null || !refreshTokens.revoke(row.id, now)) {
            val revoked = refreshTokens.revokeFamily(row.familyId, now)
            shutOut.end(listOf(row.familyId))
            log.warn("Refresh token reuse for user {}; revoked {} tokens in family {}", row.userId, revoked, row.familyId)
            throw invalidRefresh()
        }
        if (row.expiresAt <= now || users.findById(row.userId)?.status != "ACTIVE") throw invalidRefresh()
        return issueTokens(row.userId, row.familyId, now)
    }

    /** Also stops pushes to [pushToken], if it is this account's: the phone signing out. */
    @Transactional(propagation = Propagation.REQUIRED)
    fun logout(refreshToken: String, pushToken: String? = null) {
        val row = refreshTokens.findByHash(hash(refreshToken)) ?: return
        refreshTokens.revokeFamily(row.familyId, now())
        shutOut.end(listOf(row.familyId))
        if (pushToken != null) pushDevices.remove(row.userId, pushToken)
    }

    /** Ends every sign-in, on all devices. */
    @Transactional
    fun signOutEverywhere(userId: UUID): Int = end(userId, null, now())

    /** Ends every sign-in of [userId] but [keep], and says how many those were. */
    private fun end(userId: UUID, keep: UUID?, now: Instant): Int = refreshTokens.revokeOthers(userId, keep, now).also(shutOut::end).size

    /** Every sign-in ends with the old password, but the one [ChangePasswordRequest.refreshToken] belongs to. */
    @Transactional
    fun changePassword(userId: UUID, req: ChangePasswordRequest) {
        val user = users.findById(userId) ?: throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "Account not found")
        askPassword(userId, req.currentPassword, user.passwordHash)
        val errors = Validation.newPassword(req.newPassword, "newPassword")
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        val now = now()
        users.savePassword(userId, passwordEncoder.encode(req.newPassword)!!, now)
        val here = req.refreshToken?.let { refreshTokens.findByHash(hash(it)) }?.takeIf { it.userId == userId }?.familyId
        val ended = end(userId, here, now)
        log.info("Password changed for user {}; {} other sign-ins ended", userId, ended)
    }

    /**
     * For what a signed-in phone alone isn't enough for. Wrong ones count, so whoever holds someone's phone can't guess on.
     * 403, not 401: the session is fine, and a 401 would make the app refresh its tokens for nothing.
     */
    fun askPassword(userId: UUID, password: String, hash: String) {
        guesses.mayTry(userId.toString())
        if (!passwordEncoder.matches(password, hash)) {
            guesses.wrong(userId.toString())
            throw ApiException(HttpStatus.FORBIDDEN, ErrorCodes.INVALID_CREDENTIALS, "That password isn't right")
        }
        guesses.right(userId.toString())
    }

    private fun issueTokens(userId: UUID, familyId: UUID, now: Instant): TokenResponse {
        val accessTtl = props.accessTokenTtl.toKotlinDuration()
        val refreshTtl = props.refreshTokenTtl.toKotlinDuration()
        val claims = JwtClaimsSet.builder()
            .issuer(props.issuer)
            .subject(userId.toString())
            .issuedAt(now.toJavaInstant())
            .expiresAt((now + accessTtl).toJavaInstant())
            .id(Uuid7.next().toString())
            .claim(ShutOut.SESSION, familyId.toString())
            .build()
        val header = JwsHeader.with(MacAlgorithm.HS256).build()
        val accessToken = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).tokenValue

        val refreshToken = ByteArray(32).also(random::nextBytes)
            .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        refreshTokens.insert(Uuid7.next(), userId, familyId, hash(refreshToken), now + refreshTtl, now)

        return TokenResponse(
            userId = userId.toString(),
            accessToken = accessToken,
            accessTokenExpiresInSeconds = accessTtl.inWholeSeconds,
            refreshToken = refreshToken,
            refreshTokenExpiresInSeconds = refreshTtl.inWholeSeconds,
            deviceKey = devices.make(userId),
        )
    }

    private fun hash(token: String) = sha256(token.toByteArray(Charsets.UTF_8))

    private fun wrongCode(field: String) =
        ApiException.validation(listOf(FieldError(field, "INVALID_CODE", "This code isn't right, or is too old")))

    private fun mailOff() = ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.EMAIL_NOT_CONFIGURED, "This server can't send emails")

    private fun emailTaken() = ApiException(
        HttpStatus.CONFLICT,
        ErrorCodes.EMAIL_TAKEN,
        "Email already registered",
        fieldErrors = listOf(FieldError("email", ErrorCodes.EMAIL_TAKEN, "An account with this email already exists")),
    )

    private fun usernameTaken() = UserRepository.usernameTaken()

    private fun registrationClosed() = ApiException(
        HttpStatus.FORBIDDEN,
        ErrorCodes.REGISTRATION_CLOSED,
        "Registration closed",
        fieldErrors = listOf(FieldError("inviteCode", ErrorCodes.REGISTRATION_CLOSED, "You need an invite from a friend to sign up")),
    )

    private fun invalidCredentials() = ApiException(
        HttpStatus.UNAUTHORIZED,
        ErrorCodes.INVALID_CREDENTIALS,
        "Wrong username, email or password",
    )

    private fun invalidRefresh() = ApiException(
        HttpStatus.UNAUTHORIZED,
        ErrorCodes.INVALID_REFRESH_TOKEN,
        "Session expired",
        "Sign in again.",
    )
}
