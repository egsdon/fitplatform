package io.fitplatform.backend.common

import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.error.FieldError
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** The pictures the app sends: small JPEGs it has already scaled, so nothing here has to draw. */
object Jpeg {
    const val MAX_BYTES = 1024 * 1024

    fun require(bytes: ByteArray) {
        if (!isPhoto(bytes)) {
            throw ApiException.validation(listOf(FieldError(ApiPaths.IMPORT_FILE_PART, "INVALID_PHOTO", "Use a JPEG of at most ${ApiPaths.PHOTO_MAX_SIDE} pixels a side and 1 MB")))
        }
    }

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
}
