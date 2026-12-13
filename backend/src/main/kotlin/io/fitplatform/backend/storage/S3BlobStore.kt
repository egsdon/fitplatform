package io.fitplatform.backend.storage

import org.slf4j.LoggerFactory
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.NoSuchBucketException
import software.amazon.awssdk.services.s3.model.NoSuchKeyException
import software.amazon.awssdk.services.s3.model.S3Exception
import java.net.URI

/**
 * Keeps files in an S3-compatible bucket: AWS S3, Cloudflare R2, Backblaze B2 or a self-hosted server
 * (SeaweedFS in infra/docker-compose.yml). Needed once the backend runs on more than one server.
 */
class S3BlobStore(private val s3: S3Client, private val bucket: String) : BlobStore, AutoCloseable {

    override fun put(key: String, bytes: ByteArray) {
        s3.putObject({ it.bucket(bucket).key(BlobStore.requireValidKey(key)) }, RequestBody.fromBytes(bytes))
    }

    override fun get(key: String): ByteArray? = try {
        s3.getObjectAsBytes { it.bucket(bucket).key(BlobStore.requireValidKey(key)) }.asByteArray()
    } catch (_: NoSuchKeyException) {
        null
    }

    /** Deleting a key that is not there is not an error, as with the local store. */
    override fun delete(key: String) {
        s3.deleteObject { it.bucket(bucket).key(BlobStore.requireValidKey(key)) }
    }

    override fun close() = s3.close()

    companion object {
        private val log = LoggerFactory.getLogger(S3BlobStore::class.java)

        /** Connects and checks the bucket, so a wrong setting stops the server at startup rather than at the first upload. */
        fun connect(props: StorageProperties.S3): S3BlobStore {
            require(props.bucket.isNotBlank()) { "fitplatform.storage.s3.bucket is required when fitplatform.storage.type is 's3'" }
            val client = S3Client.builder()
                .httpClient(UrlConnectionHttpClient.create())
                .region(Region.of(props.region))
                .credentialsProvider(
                    if (props.accessKey.isBlank()) {
                        DefaultCredentialsProvider.builder().build()
                    } else {
                        StaticCredentialsProvider.create(AwsBasicCredentials.create(props.accessKey, props.secretKey))
                    },
                )
                .forcePathStyle(props.pathStyle)
                .apply { if (props.endpoint.isNotBlank()) endpointOverride(URI(props.endpoint)) }
                .build()
            try {
                checkBucket(client, props)
            } catch (e: Exception) {
                client.close()
                throw e
            }
            log.info("Storing files in S3 bucket '{}' at {}", props.bucket, props.endpoint.ifBlank { "AWS (${props.region})" })
            return S3BlobStore(client, props.bucket)
        }

        private fun checkBucket(client: S3Client, props: StorageProperties.S3) {
            val where = "'${props.bucket}' at ${props.endpoint.ifBlank { "AWS (${props.region})" }}"
            try {
                client.headBucket { it.bucket(props.bucket) }
            } catch (e: S3Exception) {
                val missing = e is NoSuchBucketException || e.statusCode() == 404
                if (missing && props.createBucket) {
                    client.createBucket { it.bucket(props.bucket) }
                    log.info("Created the S3 bucket {}", where)
                    return
                }
                throw IllegalStateException(
                    if (missing) "The S3 bucket $where does not exist" else "Cannot use the S3 bucket $where: HTTP ${e.statusCode()} ${e.awsErrorDetails()?.errorMessage().orEmpty()}",
                    e,
                )
            }
        }
    }
}
