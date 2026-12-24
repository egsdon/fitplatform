package io.fitplatform.backend.plus

import io.fitplatform.backend.admin.Switch
import io.fitplatform.backend.admin.Switches
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.instant
import io.fitplatform.backend.common.toOffsetDateTime
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.common.uuid
import io.fitplatform.backend.identity.SignUpRule
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.plus.PlusDto
import io.fitplatform.contracts.api.plus.PlusGiftRequest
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
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/** Who has Plus: everyone while it isn't asked for, the server's owner, and whoever a store says paid. */
@Service
class PlusService(private val jdbc: JdbcClient, private val props: PlusProperties, private val signUp: SignUpRule, private val google: GooglePlay, private val switches: Switches, private val clock: Clock) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val apple = AppStore(props.app, props.appleSandbox, AppStore.appleRoot(), clock)

    private data class Paid(val store: PlusStore, val proof: String, val until: Instant, val checkedAt: Instant, val trial: Boolean)

    fun of(userId: UUID): PlusDto {
        val account = userId.toString()
        if (!required) return PlusDto(active = true, free = true, account = account)
        if (owner(userId)) return PlusDto(active = true, free = true, account = account, giveTo = giveTo(userId))
        val paid = paid(userId)?.let { again(userId, it) }
        if (paid != null && paid.until > now()) {
            return PlusDto(true, until = paid.until, store = paid.store, account = account, trial = paid.trial, giveTo = if (paid.trial) emptyList() else giveTo(userId))
        }
        val gift = jdbc.sql(
            """
            select u.plus_gift_until as until, p.display_name as giver from user_account u
            left join plus_gift g on g.user_id = u.id and g.until = u.plus_gift_until left join user_profile p on p.user_id = g.giver_id
            where u.id = :u and u.plus_gift_until > :now
            """,
        ).param("u", userId).param("now", now().toOffsetDateTime()).query { rs, _ -> rs.instant("until") to rs.getString("giver") }.optional().orElse(null)
        if (gift != null) return PlusDto(true, until = gift.first, account = account, giftFrom = gift.second)
        return PlusDto(false, until = paid?.until, store = paid?.store, account = account)
    }

    /**
     * Friends who never had Plus, for someone who pays for it and gave none in the last [PlusDto.GIFT_DAYS] days. Not from
     * a free trial, and once for each person, so that presents bring people in and don't replace paying.
     */
    private fun giveTo(userId: UUID): List<String> = jdbc.sql(
        """
        select u.id, u.email from friendship f join user_account u on u.id = f.friend_id
        where f.user_id = :u and u.status = 'ACTIVE' and u.plus_gift_until is null
          and not exists (select 1 from plus_gift g where g.user_id = u.id) and not exists (select 1 from plus s where s.user_id = u.id)
          and not exists (select 1 from plus_gift g where g.giver_id = :u and g.at > :lately)
        order by f.since
        """,
    ).param("u", userId).param("lately", (now() - PlusDto.GIFT_DAYS.days).toOffsetDateTime())
        .query { rs, _ -> rs.uuid("id").toString() to rs.getString("email") }.list().filterNot { (_, email) -> signUp.lists(email) }.map { it.first }

    @Transactional
    fun give(userId: UUID, friendId: String): PlusDto {
        // Two at once would both see that none was given yet.
        jdbc.sql("select id from user_account where id = :u for update").param("u", userId).query { _, _ -> }.list()
        if (friendId !in of(userId).giveTo) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "You can't give them Plus now")
        val friend = UUID.fromString(friendId)
        val until = (now() + PlusDto.GIFT_DAYS.days).toOffsetDateTime()
        val given = jdbc.sql("insert into plus_gift (user_id, giver_id, at, until) values (:f, :u, :now, :until) on conflict do nothing")
            .param("f", friend).param("u", userId).param("now", now().toOffsetDateTime()).param("until", until).update()
        if (given == 0) throw ApiException(HttpStatus.CONFLICT, ErrorCodes.INVALID_STATE, "Someone was faster")
        jdbc.sql("update user_account set plus_gift_until = :until where id = :f").param("until", until).param("f", friend).update()
        return of(userId)
    }

    fun has(userId: UUID): Boolean = gift(userId) || (paid(userId)?.until ?: return false) > now()

    /** The same, after asking the store once more. */
    fun active(userId: UUID): Boolean = has(userId) || of(userId).active

    /** Those of [users] who have it, with one question to the database however many they are. */
    fun among(users: Collection<UUID>): Set<UUID> {
        if (!required || users.isEmpty()) return users.toSet()
        return jdbc.sql(
            """
            select u.id, u.email, coalesce(u.plus_gift_until > :now, false) or coalesce(p.until > :now, false) as has
            from user_account u left join plus p on p.user_id = u.id where u.id = any(cast(:of as uuid[]))
            """,
        ).param("now", now().toOffsetDateTime()).param("of", users.joinToString(",", "{", "}"))
            .query { rs, _ -> rs.uuid("id").takeIf { rs.getBoolean("has") || signUp.lists(rs.getString("email")) } }.list().filterNotNull().toSet()
    }

    /** Throws for who doesn't have it. */
    fun need(userId: UUID) {
        if (!active(userId)) throw ApiException(HttpStatus.PAYMENT_REQUIRED, ErrorCodes.PLUS_NEEDED, "This is part of Streethold Plus")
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
            insert into plus (user_id, store, product, proof, until, checked_at, trial) values (:u, :s, :p, :proof, :until, :now, :trial)
            on conflict (user_id) do update set store = excluded.store, product = excluded.product, proof = excluded.proof, until = excluded.until, checked_at = excluded.checked_at, trial = excluded.trial
            where excluded.until >= plus.until or plus.store = excluded.store and plus.proof = excluded.proof
            """,
        ).param("u", userId).param("s", store.name).param("p", s.plan.product).param("proof", s.proof)
            .param("trial", s.trial).param("until", s.until.toOffsetDateTime()).param("now", now().toOffsetDateTime()).update()
    }

    private fun paid(userId: UUID): Paid? = jdbc.sql("select store, proof, until, checked_at, trial from plus where user_id = :u").param("u", userId)
        .query { rs, _ -> Paid(PlusStore.valueOf(rs.getString("store")), rs.getString("proof"), rs.instant("until"), rs.instant("checked_at"), rs.getBoolean("trial")) }.optional().orElse(null)

    private fun gift(userId: UUID): Boolean =
        !required || jdbc.sql("select email, plus_gift_until > :now as given from user_account where id = :u").param("now", now().toOffsetDateTime()).param("u", userId)
            .query { rs, _ -> rs.getBoolean("given") || signUp.lists(rs.getString("email")) }.optional().orElse(false)

    private fun owner(userId: UUID): Boolean = signUp.lists(jdbc.sql("select email from user_account where id = :u").param("u", userId).query(String::class.java).single())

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

    @PostMapping(ApiPaths.ME_PLUS_GIFTS)
    fun give(@AuthenticationPrincipal jwt: Jwt, @RequestBody request: PlusGiftRequest): PlusDto = plus.give(jwt.userId(), request.friendId)
}
