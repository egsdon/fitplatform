package io.fitplatform.backend.push

import io.fitplatform.backend.activity.ActivityDeleted
import io.fitplatform.backend.activity.ActivityImported
import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.friends.FollowAsked
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.FieldError
import io.fitplatform.contracts.api.push.PushDeviceDto
import io.fitplatform.contracts.api.push.PushPlatform
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.transaction.event.TransactionalEventListener
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.toKotlinInstant

/**
 * Keeps each person's phones' push addresses, and tells their phones to refresh when something they sync changes.
 * Changes close together go out as one push, and a person gets at most one per [PushProperties.minInterval].
 * This is per server: with several servers, each paces its own. A push that a restart drops is caught up
 * when the app next opens, as it always refreshes then.
 */
@Service
class PushService(
    private val devices: PushDeviceRepository,
    transports: List<PushTransport>,
    private val props: PushProperties,
    private val clock: Clock,
) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val transports = transports.filter { it.enabled }.associateBy { it.platform }
    private val scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("push-pacing").daemon().factory())
    private val sending = Executors.newVirtualThreadPerTaskExecutor()
    private val scheduled = ConcurrentHashMap.newKeySet<UUID>()
    private val lastSent = ConcurrentHashMap<UUID, Long>()

    init {
        log.info("Push: Android {}, iOS {}", onOff(PushPlatform.ANDROID), onOff(PushPlatform.IOS))
    }

    val on: Boolean get() = transports.isNotEmpty()

    /** Stored only while this server can push to the platform; otherwise accepted and dropped. */
    fun register(userId: UUID, device: PushDeviceDto) {
        validate(device.platform, device.token)
        if (device.platform !in transports) return
        devices.register(userId, device.platform, device.token, clock.instant().toKotlinInstant())
    }

    /** Something [userId]'s phones sync has changed: they refresh soon. */
    fun changed(userId: UUID) {
        if (transports.isEmpty() || !scheduled.add(userId)) return
        val now = clock.millis()
        val earliest = (lastSent[userId] ?: Long.MIN_VALUE / 2) + props.minInterval.toMillis()
        val delay = maxOf(props.coalesce.toMillis(), earliest - now)
        scheduler.schedule({ sending.execute { sendNow(userId) } }, delay, TimeUnit.MILLISECONDS)
    }

    private fun sendNow(userId: UUID) {
        scheduled.remove(userId)
        val now = clock.millis()
        lastSent[userId] = now
        lastSent.entries.removeIf { now - it.value > props.minInterval.toMillis() }
        val seenSince = clock.instant().minus(props.staleAfter).toKotlinInstant()
        val targets = runCatching { devices.active(userId, seenSince) }
            .getOrElse { log.warn("Couldn't read push addresses", it); return }
        for (device in targets) {
            val transport = transports[device.platform] ?: continue
            val result = runCatching { transport.send(device.token) }
                .getOrElse { log.warn("A {} push failed", device.platform, it); SendResult.FAILED }
            if (result == SendResult.GONE) devices.removeToken(device.token)
        }
    }

    private fun validate(platform: PushPlatform, token: String) {
        val pattern = if (platform == PushPlatform.IOS) IOS_TOKEN else ANDROID_TOKEN
        if (token.length > PushDeviceDto.MAX_TOKEN_LENGTH || !pattern.matches(token)) {
            throw ApiException.validation(listOf(FieldError("token", "INVALID", "Not a push address from ${platform.name}.")))
        }
    }

    private fun onOff(platform: PushPlatform) = if (platform in transports) "on" else "off"

    override fun destroy() {
        scheduler.shutdownNow()
        sending.shutdown()
    }

    companion object {
        /** Apple's device token, in hex. */
        private val IOS_TOKEN = Regex("[0-9a-fA-F]{32,200}")
        /** Firebase's registration token. */
        private val ANDROID_TOKEN = Regex("[A-Za-z0-9_:.\\-]{20,4096}")
    }
}

/** After the change is committed, so the phone's refresh finds it. */
@Component
class PushOnChanges(private val push: PushService, private val jdbc: JdbcClient) {
    /** Also those who have them as a rival: they may just have been passed. */
    @TransactionalEventListener(fallbackExecution = true)
    fun on(event: ActivityImported) {
        push.changed(event.userId)
        if (push.on) jdbc.sql("select user_id from rival where rival_id = :u").param("u", event.userId).query { rs, _ -> rs.getObject(1, UUID::class.java) }.list().forEach(push::changed)
    }

    @TransactionalEventListener(fallbackExecution = true)
    fun on(event: FollowAsked) = push.changed(event.followedId)

    @TransactionalEventListener(fallbackExecution = true)
    fun on(event: ActivityDeleted) = push.changed(event.userId)
}

@RestController
class PushDeviceController(private val push: PushService) {

    /** This phone receives the app's silent pushes. */
    @PutMapping(ApiPaths.ME_PUSH_DEVICES)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun register(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: PushDeviceDto) {
        push.register(jwt.userId(), req)
    }
}
