package io.fitplatform.backend.activity

import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.RecordsDto
import io.fitplatform.contracts.api.activity.Sport
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.util.UUID

@RestController
class ActivityController(
    private val imports: ActivityImportService,
    private val activities: ActivityService,
) {

    /** A `.fit` file or a `.zip` of them. Processed before responding; re-uploading the same file is harmless. */
    @PostMapping(ApiPaths.ACTIVITIES_IMPORT, consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun import(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestPart(ApiPaths.IMPORT_FILE_PART) file: MultipartFile,
    ): ImportResultDto = imports.import(jwt.userId(), file.originalFilename?.takeIf { it.isNotBlank() } ?: "upload", file.bytes)

    @GetMapping(ApiPaths.ACTIVITIES)
    fun list(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(required = false) sport: Sport?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: Int?,
    ): ActivityPageDto = activities.page(jwt.userId(), sport, from, to, cursor, limit)

    @GetMapping(ApiPaths.ACTIVITY)
    fun detail(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ActivityDetailDto =
        activities.detail(jwt.userId(), id)

    @GetMapping(ApiPaths.ACTIVITY_STREAMS)
    fun streams(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: UUID,
        @RequestParam(required = false) metrics: String?,
        @RequestParam(required = false) maxPoints: Int?,
    ): ActivityStreamsDto = activities.streams(jwt.userId(), id, metrics, maxPoints)

    @DeleteMapping(ApiPaths.ACTIVITY)
    fun delete(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID): ResponseEntity<Void> {
        activities.delete(jwt.userId(), id)
        return ResponseEntity.noContent().build()
    }

    @GetMapping(ApiPaths.ME_RECORDS)
    fun records(@AuthenticationPrincipal jwt: Jwt): RecordsDto = activities.records(jwt.userId())
}
