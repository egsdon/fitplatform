package io.fitplatform.backend.account

import io.fitplatform.backend.common.ApiException
import io.fitplatform.backend.common.Uuid7
import io.fitplatform.backend.common.userId
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.ErrorCodes
import io.fitplatform.contracts.api.error.FieldError
import jakarta.servlet.http.HttpServletResponse
import java.io.ByteArrayInputStream
import java.util.UUID
import javax.imageio.ImageIO
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

/** Your profile picture: a small JPEG the app has already cropped, so nothing here has to draw. */
@Service
class ProfilePhotos(private val accounts: AccountRepository, private val blobs: BlobStore) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** The picture's key, whose last part changes with every new picture; null without one. */
    fun key(userId: UUID): String? = (accounts.find(userId) ?: throw missing("Account not found")).photoKey

    fun read(key: String): ByteArray? = blobs.get(key)

    fun set(userId: UUID, jpeg: ByteArray) {
        if (!isPhoto(jpeg)) {
            throw ApiException.validation(listOf(FieldError(ApiPaths.IMPORT_FILE_PART, "INVALID_PHOTO", "Use a JPEG of at most ${ApiPaths.PHOTO_MAX_SIDE} pixels a side and 1 MB")))
        }
        val before = key(userId)
        val key = "photo/$userId/${Uuid7.next()}.jpg"
        blobs.put(key, jpeg)
        // No row: the account was deleted meanwhile, and its files with it.
        if (!accounts.savePhotoKey(userId, before, key)) {
            drop(key)
            throw ApiException(HttpStatus.CONFLICT, ErrorCodes.VERSION_CONFLICT, "Your picture was just changed. Try again.")
        }
        before?.let(::drop)
    }

    fun remove(userId: UUID) {
        val before = key(userId) ?: return
        if (accounts.savePhotoKey(userId, before, null)) drop(before)
    }

    private fun drop(key: String) = runCatching { blobs.delete(key) }.onFailure { log.warn("Could not delete an old profile picture", it) }

    private fun missing(title: String) = ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, title)

    private fun isPhoto(bytes: ByteArray): Boolean {
        if (bytes.size !in 4..MAX_BYTES || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return false
        // Only its size is read, so a picture made to unpack into gigabytes does nothing here.
        return runCatching {
            ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                val reader = ImageIO.getImageReadersByFormatName("jpeg").next()
                try {
                    reader.input = input
                    reader.getWidth(0) in 1..ApiPaths.PHOTO_MAX_SIDE && reader.getHeight(0) in 1..ApiPaths.PHOTO_MAX_SIDE
                } finally {
                    reader.dispose()
                }
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val MAX_BYTES = 1024 * 1024
    }
}

@RestController
class PhotoController(private val photos: ProfilePhotos) {
    @GetMapping(ApiPaths.ME_PHOTO)
    fun get(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader(HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?,
        response: HttpServletResponse,
    ) {
        val key = photos.key(jwt.userId())
        val tag = key?.let { "\"${it.substringAfterLast('/').removeSuffix(".jpg")}\"" }
        if (tag != null && tag == ifNoneMatch) {
            response.status = HttpStatus.NOT_MODIFIED.value()
            return
        }
        val bytes = key?.let(photos::read) ?: throw ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "No profile picture")
        response.contentType = MediaType.IMAGE_JPEG_VALUE
        response.setHeader(HttpHeaders.ETAG, tag)
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-cache")
        response.setHeader("X-Content-Type-Options", "nosniff")
        response.outputStream.write(bytes)
    }

    @PostMapping(ApiPaths.ME_PHOTO, consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun set(@AuthenticationPrincipal jwt: Jwt, @RequestPart(ApiPaths.IMPORT_FILE_PART) file: MultipartFile) = photos.set(jwt.userId(), file.bytes)

    @DeleteMapping(ApiPaths.ME_PHOTO)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun remove(@AuthenticationPrincipal jwt: Jwt) = photos.remove(jwt.userId())
}
