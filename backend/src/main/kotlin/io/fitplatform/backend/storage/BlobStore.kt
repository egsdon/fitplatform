package io.fitplatform.backend.storage

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Stores original uploaded files (FIT) so they can be re-parsed when the parser improves. */
interface BlobStore {
    fun put(key: String, bytes: ByteArray)
    fun get(key: String): ByteArray?
    fun delete(key: String)

    companion object {
        private val KEY = Regex("[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*")

        /** Keys are relative paths of safe characters, the same for every store. */
        fun requireValidKey(key: String): String = key.also { require(KEY.matches(it) && ".." !in it.split('/')) { "Invalid blob key" } }
    }
}

@ConfigurationProperties("fitplatform.storage")
data class StorageProperties(
    /** `local`: files on this server's disk (one server). `s3`: an S3-compatible bucket (any number of servers). */
    val type: String = "local",
    /** Directory for [FileSystemBlobStore]. */
    val localDir: String = "./data/blobs",
    val s3: S3 = S3(),
) {
    data class S3(
        /** Empty for AWS S3. Otherwise the provider's endpoint, e.g. Cloudflare R2's account URL or http://localhost:8333 for SeaweedFS. */
        val endpoint: String = "",
        val region: String = "us-east-1",
        val bucket: String = "",
        /** Empty: the AWS default credential chain (environment, instance or task role). */
        val accessKey: String = "",
        val secretKey: String = "",
        /** Bucket in the path (endpoint/bucket/key) rather than the host name: what self-hosted servers expect. */
        val pathStyle: Boolean = false,
        /** Create the bucket at startup if it is missing. For local development; production buckets are set up beforehand. */
        val createBucket: Boolean = false,
    )
}

@Configuration
class StorageConfiguration {
    @Bean(destroyMethod = "close")
    fun blobStore(props: StorageProperties): BlobStore = when (props.type) {
        "local" -> FileSystemBlobStore(props)
        "s3" -> S3BlobStore.connect(props.s3)
        else -> error("fitplatform.storage.type must be 'local' or 's3', not '${props.type}'")
    }
}

/** Keeps files on the local disk: right for development and a single server. */
class FileSystemBlobStore(props: StorageProperties) : BlobStore, AutoCloseable {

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

    override fun close() = Unit

    private fun resolve(key: String): Path =
        root.resolve(BlobStore.requireValidKey(key)).normalize().also { require(it.startsWith(root)) { "Invalid blob key" } }
}
