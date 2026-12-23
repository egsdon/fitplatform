package io.fitplatform.backend.plus

import io.fitplatform.backend.admin.Switch
import io.fitplatform.backend.admin.Switches
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.identity.SignUpRule
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusPurchaseRequest
import io.fitplatform.contracts.api.plus.PlusStore
import java.time.Clock
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.toKotlinInstant
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/** Who has Plus: everyone while it isn't asked for, the server's owner, and whoever a store says paid. */
@Service
class PlusService(private val jdbc: JdbcClient, private val props: PlusProperties, private val signUp: SignUpRule, private val google: GooglePlay, private val switches: Switches, private val clock: Clock) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val apple = AppStore(props.app, props.appleSandbox, AppStore.appleRoot(), clock)

    private data class Paid(val store: PlusStore, val proof: String, val until: Instant, val checkedAt: Instant)

    fun of(userId: UUID): PlusDto {
        if (gift(userId)) return PlusDto(active = true, free = true, account = userId.toString())
        val paid = paid(userId)?.let { again(userId, it) }
        return PlusDto(paid != null && paid.until > now(), until = paid?.until, store = paid?.store, account = userId.toString())
    }

    fun has(userId: UUID): Boolean = gift(userId) || (paid(userId)?.until ?: return false) > now()

    /** Throws for who doesn't have it, after asking the store once more. */
    fun need(userId: UUID) {
        if (!has(userId) && !of(userId).active) throw ApiException(HttpStatus.PAYMENT_REQUIRED, ErrorCodes.PLUS_NEEDED, "This is part of FitPlatform Plus")
    }

    fun bought(userId: UUID, store: PlusStore, proof: String): PlusDto {
        try {
            save(userId, store, ask(userId, store, proof))
        } catch (e: PurchaseRefused) {
            throw ApiException(HttpStatus.UNPROCESSABLE_CONTENT, ErrorCodes.PURCHASE_REFUSED, "This purchase doesn't count", e.message)
        } catch (e: StoreUnavailable) {
            log.warn("A purchase couldn't be checked: {}", e.message)
            throw ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCodes.STORE_UNAVAILABLE, "The store can't be asked right now")
        }
        return of(userId)
    }

    private fun ask(userId: UUID, store: PlusStore, proof: String): Subscription = when (store) {
        PlusStore.GOOGLE -> google.check(proof, userId)
        PlusStore.APPLE -> apple.check(proof, userId)
    }

    /**
     * Google is asked again once a day, and hourly after the end, for renewals and refunds. Apple's renewals come from the
     * phone, which sends its newest transaction when the app opens.
     */
    private fun again(userId: UUID, paid: Paid): Paid {
        val wait = if (paid.until > now()) 1.days else 1.hours
        if (paid.store != PlusStore.GOOGLE || now() - paid.checkedAt < wait || now() - paid.until > GIVE_UP) return paid
        return try {
            save(userId, paid.store, ask(userId, paid.store, paid.proof))
            paid(userId)!!
        } catch (e: PurchaseRefused) {
            // A second ago: the end is over, also for a look in the same tick of the clock.
            jdbc.sql("update plus set until = least(until, cast(:now as timestamptz) - interval '1 second'), checked_at = :now where user_id = :u").param("now", now().toOffsetDateTime()).param("u", userId).update()
            paid(userId)!!
        } catch (e: StoreUnavailable) {
            log.warn("A subscription couldn't be checked again: {}", e.message)
            paid
        }
    }

    private fun save(userId: UUID, store: PlusStore, s: Subscription) {
        // The store said whose it is, so whoever had it here before can't be anyone else.
        jdbc.sql(
            """
            insert into plus (user_id, store, product, proof, until, checked_at) values (:u, :s, :p, :proof, :until, :now)
            on conflict (user_id) do update set store = excluded.store, product = excluded.product, proof = excluded.proof, until = excluded.until, checked_at = excluded.checked_at
            where excluded.until >= plus.until or plus.store = excluded.store and plus.proof = excluded.proof
            """,
        ).param("u", userId).param("s", store.name).param("p", PlusDto.PRODUCT).param("proof", s.proof)
            .param("until", s.until.toOffsetDateTime()).param("now", now().toOffsetDateTime()).update()
    }

    private fun paid(userId: UUID): Paid? = jdbc.sql("select store, proof, until, checked_at from plus where user_id = :u").param("u", userId)
        .query { rs, _ -> Paid(PlusStore.valueOf(rs.getString("store")), rs.getString("proof"), rs.instant("until"), rs.instant("checked_at")) }.optional().orElse(null)

    private fun gift(userId: UUID): Boolean =
        !required || jdbc.sql("select email, plus_gift_until > :now as given from user_account where id = :u").param("now", now().toOffsetDateTime()).param("u", userId)
            .query { rs, _ -> rs.getBoolean("given") || signUp.lists(rs.getString("email")) }.optional().orElse(false)

    /** Whether Plus is asked for at all. */
    val required: Boolean get() = switches.of(Switch.PLUS_REQUIRED) ?: props.required

    private fun now() = clock.instant().toKotlinInstant()

    private companion object {
        /** Someone who left isn't asked about for ever. */
        val GIVE_UP = 60.days
    }
}

@RestController
class PlusController(private val plus: PlusService) {
    @GetMapping(ApiPaths.ME_PLUS)
    fun plus(@AuthenticationPrincipal jwt: Jwt): PlusDto = plus.of(jwt.userId())

    @PostMapping(ApiPaths.ME_PLUS)
    fun bought(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: PlusPurchaseRequest): PlusDto = plus.bought(jwt.userId(), request.store, request.proof)
}
