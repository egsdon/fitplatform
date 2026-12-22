package io.fitplatform.backend.integration

import io.fitplatform.backend.common.userId
import io.fitplatform.backend.integration.garmin.GarminConnectionService
import io.fitplatform.backend.integration.garmin.GarminSyncService
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.integration.ConnectIntegrationDto
import io.fitplatform.contracts.api.integration.GarminKeyRequest
import io.fitplatform.contracts.api.integration.GarminSyncDto
import io.fitplatform.contracts.api.integration.IntegrationDto
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class IntegrationController(private val garmin: GarminConnectionService, private val sync: GarminSyncService) {

    @GetMapping(ApiPaths.INTEGRATIONS)
    fun list(@AuthenticationPrincipal jwt: Jwt): List<IntegrationDto> = listOf(garmin.status(jwt.userId()))

    @PostMapping(ApiPaths.GARMIN_CONNECT)
    fun connectGarmin(@AuthenticationPrincipal jwt: Jwt): ConnectIntegrationDto = jwt.userId().let { user ->
        if (garmin.personalOwner() == user) sync.connect(user) else garmin.start(user)
    }

    /** Keeps the owner's Personal API key, given in the app, once Garmin has accepted it. */
    @PostMapping(ApiPaths.GARMIN_KEY)
    fun setGarminKey(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: GarminKeyRequest): IntegrationDto =
        sync.connectWithKey(jwt.userId(), req.apiKey)

    /** Asks Garmin for new activities now, for an app that was just opened. Also happens by itself every 10 minutes. */
    @PostMapping(ApiPaths.GARMIN_SYNC)
    fun syncGarmin(@AuthenticationPrincipal jwt: Jwt): GarminSyncDto = sync.checkNow(jwt.userId())

    /** The browser lands here from Garmin; it is sent on to the app. */
    @GetMapping(ApiPaths.GARMIN_CALLBACK)
    @ResponseStatus(HttpStatus.FOUND)
    fun garminCallback(
        @RequestParam(required = false) state: String?,
        @RequestParam(required = false) code: String?,
        @RequestParam(required = false) error: String?,
    ): ResponseEntity<Void> = ResponseEntity.status(HttpStatus.FOUND).location(garmin.finish(state, code, error)).build()

    @DeleteMapping(ApiPaths.INTEGRATION_GARMIN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun disconnectGarmin(@AuthenticationPrincipal jwt: Jwt) = garmin.disconnect(jwt.userId())
}
