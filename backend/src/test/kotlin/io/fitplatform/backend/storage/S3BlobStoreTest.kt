package io.fitplatform.backend.storage

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.util.UUID
import kotlin.random.Random
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Runs against a real S3-compatible server, named by FITPLATFORM_TEST_S3_ENDPOINT (CI starts SeaweedFS;
 * locally see the README). Without it these tests are skipped, not passed.
 */
@EnabledIfEnvironmentVariable(named = TestS3.ENDPOINT_VAR, matches = ".+")
class S3BlobStoreTest {

    private val props = TestS3.props(bucket = "fitplatform-test-${UUID.randomUUID()}")

    @Test
    fun `stores, reads, replaces and deletes files`() {
        S3BlobStore.connect(props).use { store ->
            val key = "fit/${UUID.randomUUID()}/run.fit"
            val first = Random.nextBytes(6 * 1024 * 1024) // bigger than one 5 MB part, still a single upload
            val second = "replaced".toByteArray()
            assertNull(store.get(key))
            store.put(key, first)
            assertContentEquals(first, store.get(key))
            store.put(key, second)
            assertContentEquals(second, store.get(key))
            store.delete(key)
            assertNull(store.get(key))
            store.delete(key) // already gone: not an error
            assertFailsWith<IllegalArgumentException> { store.put("fit/../escape.fit", second) }
            assertFailsWith<IllegalArgumentException> { store.get("/absolute.fit") }
        }
    }

    @Test
    fun `a missing bucket or refused credentials stop the server at startup with a clear message`() {
        val missing = assertFailsWith<IllegalStateException> {
            S3BlobStore.connect(props.copy(bucket = "fitplatform-missing-${UUID.randomUUID()}", createBucket = false))
        }
        assertContains(missing.message!!, "does not exist")

        S3BlobStore.connect(props).close() // creates the bucket
        val refused = assertFailsWith<IllegalStateException> { S3BlobStore.connect(props.copy(secretKey = "not-the-secret")) }
        assertContains(refused.message!!, "Cannot use the S3 bucket")
        assertContains(refused.message!!, "403")
    }
}

/** The S3 server the storage tests use; the default keys are the local development ones in infra/seaweedfs/s3.json. */
object TestS3 {
    const val ENDPOINT_VAR = "FITPLATFORM_TEST_S3_ENDPOINT"

    fun props(bucket: String) = StorageProperties.S3(
        endpoint = System.getenv(ENDPOINT_VAR).orEmpty(),
        region = "us-east-1",
        bucket = bucket,
        accessKey = System.getenv("FITPLATFORM_TEST_S3_ACCESS_KEY") ?: "fitplatform-dev",
        secretKey = System.getenv("FITPLATFORM_TEST_S3_SECRET_KEY") ?: "fitplatform-dev-secret",
        pathStyle = true,
        createBucket = true,
    )
}
