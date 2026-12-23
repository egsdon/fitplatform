package io.fitplatform.backend.activity

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.userId
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivityDetailDto
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.ActivityStreamsDto
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.NewActivityRequest
import io.fitplatform.contracts.api.activity.RecordsDto
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.error.ErrorCodes
import jakarta.servlet.http.HttpServletResponse
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.util.UUID

@RestController
class ActivityController(
    private val imports: ActivityImportService,
    private val activities: ActivityService,
    private val story: ActivityStory,
    private val manual: ManualActivities,
) {
    private val largeOnes = Semaphore(1, true)

    /** A `.fit` or `.gpx` file, or a `.zip` of them. Processed before responding; re-uploading the same file is harmless. */
    @PostMapping(ApiPaths.ACTIVITIES_IMPORT, consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun import(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestPart(ApiPaths.IMPORT_FILE_PART) file: MultipartFile,
    ): ImportResultDto {
        val name = file.originalFilename?.takeIf { it.isNotBlank() } ?: "upload"
        val large = file.size > LARGE || file.inputStream.use { it.readNBytes(2) }.contentEquals(ZIP)
        if (!large) return imports.import(jwt.userId(), name, file.bytes)
        // Held in memory while it is read: several large ones at once are more than a small server has.
        if (!largeOnes.tryAcquire(30, TimeUnit.SECONDS)) {
            throw ApiException(HttpStatus.TOO_MANY_REQUESTS, ErrorCodes.RATE_LIMITED, "Busy with another import", "Try again in a minute.")
        }
        return try {
            imports.import(jwt.userId(), name, file.bytes)
        } finally {
            largeOnes.release()
        }
    }

    /** One added by hand. */
    @PostMapping(ApiPaths.ACTIVITIES)
    @ResponseStatus(HttpStatus.CREATED)
    fun add(@AuthenticationPrincipal jwt: Jwt, @RequestBody req: NewActivityRequest): ActivitySummaryDto = manual.add(jwt.userId(), req)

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

    /** Its name and your note. */
    @PutMapping(ApiPaths.ACTIVITY)
    fun change(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestBody req: ActivityChangeRequest): ActivitySummaryDto =
        story.change(jwt.userId(), id, req)

    @PostMapping(ApiPaths.ACTIVITY_PHOTOS, consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun addPhoto(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @RequestPart(ApiPaths.IMPORT_FILE_PART) file: MultipartFile): ActivitySummaryDto =
        story.addPhoto(jwt.userId(), id, file.bytes)

    /** A photo never changes under its id, so the app keeps it. */
    @GetMapping(ApiPaths.ACTIVITY_PHOTO)
    fun photo(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable photo: UUID, response: HttpServletResponse) {
        val bytes = story.photo(jwt.userId(), id, photo)
        response.contentType = MediaType.IMAGE_JPEG_VALUE
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, max-age=31536000, immutable")
        response.setHeader("X-Content-Type-Options", "nosniff")
        response.outputStream.write(bytes)
    }

    @DeleteMapping(ApiPaths.ACTIVITY_PHOTO)
    fun removePhoto(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @PathVariable photo: UUID): ActivitySummaryDto =
        story.removePhoto(jwt.userId(), id, photo)

    @GetMapping(ApiPaths.ME_RECORDS)
    fun records(@AuthenticationPrincipal jwt: Jwt): RecordsDto = activities.records(jwt.userId())

    private companion object {
        const val LARGE = 2L * 1024 * 1024
        val ZIP = byteArrayOf('P'.code.toByte(), 'K'.code.toByte())
    }
}
