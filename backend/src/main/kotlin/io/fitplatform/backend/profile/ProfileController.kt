package io.fitplatform.backend.profile

import io.fitplatform.backend.common.parseIfMatch
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController

@RestController
class ProfileController(private val profiles: ProfileService) {

    @GetMapping(ApiPaths.ME_PROFILE)
    fun get(@AuthenticationPrincipal jwt: Jwt): ResponseEntity<ProfileDto> =
        profiles.get(jwt.userId()).withETag()

    @PutMapping(ApiPaths.ME_PROFILE)
    fun update(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader(ApiPaths.HEADER_IF_MATCH, required = false) ifMatch: String?,
        @RequestBody req: UpdateProfileRequest,
    ): ResponseEntity<ProfileDto> {
        val version = parseIfMatch(ifMatch, "profile")
        return profiles.update(jwt.userId(), version, req).withETag()
    }

    private fun ProfileDto.withETag() = ResponseEntity.ok().eTag("\"$version\"").body(this)
}
