package io.fitplatform.backend.activity

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Jpeg
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ActivityChangeRequest
import io.fitplatform.contracts.api.activity.ActivitySummaryDto
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import java.time.Clock
import java.util.UUID
import kotlin.time.toKotlinInstant
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service

/** What you add to an activity yourself: its name, a note and photos. */
@Service
class ActivityStory(private val activities: ActivityRepository, private val blobs: BlobStore, private val clock: Clock) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun change(userId: UUID, id: UUID, req: ActivityChangeRequest): ActivitySummaryDto {
        val name = req.name.trim()
        val note = req.note?.trim()?.ifEmpty { null }
        val errors = buildList {
            if (name.length !in 1..ActivityChangeRequest.MAX_NAME) add(FieldError("name", "INVALID", "Use 1 to ${ActivityChangeRequest.MAX_NAME} characters."))
            if ((note?.length ?: 0) > ActivityChangeRequest.MAX_NOTE) add(FieldError("note", "TOO_LONG", "Use at most ${ActivityChangeRequest.MAX_NOTE} characters."))
        }
        if (errors.isNotEmpty()) throw ApiException.validation(errors)
        return activities.saveStory(userId, id, name, note, req.hidden, now()) ?: throw missing("Activity not found")
    }

    fun addPhoto(userId: UUID, id: UUID, jpeg: ByteArray): ActivitySummaryDto {
        Jpeg.require(jpeg)
        val before = activities.findTimed(userId, id)?.summary ?: throw missing("Activity not found")
        if (before.photos.size >= ApiPaths.ACTIVITY_MAX_PHOTOS) throw full()
        val photo = Uuid7.next()
        val key = ActivityRepository.photoKey(userId, photo)
        blobs.put(key, jpeg)
        // No row: it was deleted, or filled up, meanwhile.
        return activities.addPhoto(userId, id, photo, now()) ?: run {
            drop(key)
            throw full()
        }
    }

    fun photo(userId: UUID, id: UUID, photo: UUID): ByteArray {
        val has = activities.findTimed(userId, id)?.summary?.photos?.contains(photo.toString()) == true
        return (if (has) blobs.get(ActivityRepository.photoKey(userId, photo)) else null) ?: throw missing("Photo not found")
    }

    fun removePhoto(userId: UUID, id: UUID, photo: UUID): ActivitySummaryDto {
        val after = activities.removePhoto(userId, id, photo, now()) ?: throw missing("Photo not found")
        drop(ActivityRepository.photoKey(userId, photo))
        return after
    }

    private fun now() = clock.instant().toKotlinInstant()

    private fun drop(key: String) = runCatching { blobs.delete(key) }.onFailure { log.warn("Could not delete a photo", it) }

    private fun full() = ApiException(HttpStatus.CONFLICT, ErrorCodes.VERSION_CONFLICT, "An activity has room for ${ApiPaths.ACTIVITY_MAX_PHOTOS} photos.")

    private fun missing(title: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, title)
}
