package io.fitplatform.backend.storage

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Stores original uploaded files (FIT) so they can be re-parsed when the parser improves. */
interface BlobStore {
    fun put(key: String, bytes: ByteArray)
    fun get(key: String): ByteArray?
    fun delete(key: String)
}

@ConfigurationProperties("fitplatform.storage")
data class StorageProperties(
    /** Directory for [FileSystemBlobStore]. */
    val localDir: String = "./data/blobs",
)

/**
 * Keeps files on the local disk: right for development and a single server.
 * An S3-compatible store (MinIO locally) replaces it when the backend is deployed with more than one instance.
 */
@Component
class FileSystemBlobStore(props: StorageProperties) : BlobStore {

    private val root: Path = Path.of(props.localDir).toAbsolutePath().normalize()

    override fun put(key: String, bytes: ByteArray) {
        val target = resolve(key)
        Files.createDirectories(target.parent)
        // Write then move, so a crash never leaves a half-written file under the final name.
        val tmp = Files.createTempFile(target.parent, ".upload-", ".tmp")
        try {
            Files.write(tmp, bytes)
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    override fun get(key: String): ByteArray? = resolve(key).takeIf(Files::exists)?.let(Files::readAllBytes)

    override fun delete(key: String) {
        Files.deleteIfExists(resolve(key))
    }

    private fun resolve(key: String): Path {
        require(KEY.matches(key)) { "Invalid blob key" }
        return root.resolve(key).normalize().also { require(it.startsWith(root)) { "Invalid blob key" } }
    }

    private companion object {
        val KEY = Regex("[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*")
    }
}
