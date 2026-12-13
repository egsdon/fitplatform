package io.fitplatform.backend.profile

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.profile.ProfileDto
import io.fitplatform.contracts.api.profile.UpdateProfileRequest
import org.springframework.http.HttpStatus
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
        val version = parseVersion(ifMatch)
        return profiles.update(jwt.userId(), version, req).withETag()
    }

    private fun ProfileDto.withETag() = ResponseEntity.ok().eTag("\"$version\"").body(this)

    /** Accepts `"3"`, `W/"3"` or a bare `3`. */
    private fun parseVersion(ifMatch: String?): Long {
        if (ifMatch.isNullOrBlank()) {
            throw ApiException(
                HttpStatus.PRECONDITION_REQUIRED,
                ErrorCodes.PRECONDITION_REQUIRED,
                "If-Match header required",
                "Send the profile version you edited in the If-Match header.",
            )
        }
        return ifMatch.trim().removePrefix("W/").trim('"').toLongOrNull()
            ?: throw ApiException(
                HttpStatus.BAD_REQUEST,
                ErrorCodes.MALFORMED_REQUEST,
                "Invalid If-Match header",
            )
    }
}
