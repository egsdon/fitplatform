package io.fitplatform.backend.storage

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.bearer
import io.fitplatform.backend.decode
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.ImportResultDto
import io.fitplatform.contracts.api.activity.ImportStatus
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import java.util.UUID
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The whole backend with `fitplatform.storage.type=s3`: imports keep the original file in the bucket, deletes remove it. */
@EnabledIfEnvironmentVariable(named = TestS3.ENDPOINT_VAR, matches = ".+")
class S3StorageApiTest : IntegrationTest() {

    @Autowired
    private lateinit var store: BlobStore

    @Test
    fun `an imported file is kept in the bucket and removed with the activity`() {
        assertIs<S3BlobStore>(store)
        val token = register()
        val run = FitFixtures.activity()
        val res = perform(
            MockMvcRequestBuilders.multipart(ApiPaths.ACTIVITIES_IMPORT)
                .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "run.fit", "application/octet-stream", run))
                .apply { header("Authorization", "Bearer ${token.accessToken}") },
        )
        assertEquals(200, res.response.status, res.response.contentAsString)
        val item = res.decode<ImportResultDto>().items.single()
        assertEquals(ImportStatus.IMPORTED, item.status)

        val key = "fit/${token.userId}/${item.activityId}.fit"
        assertContentEquals(run, store.get(key))

        assertEquals(204, perform(MockMvcRequestBuilders.delete(ApiPaths.activity(item.activityId!!)).bearer(token.accessToken)).response.status)
        assertNull(store.get(key))
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun s3Properties(registry: DynamicPropertyRegistry) {
            val s3 = TestS3.props(bucket = "fitplatform-api-test-${UUID.randomUUID()}")
            registry.add("fitplatform.storage.type") { "s3" }
            registry.add("fitplatform.storage.s3.endpoint") { s3.endpoint }
            registry.add("fitplatform.storage.s3.region") { s3.region }
            registry.add("fitplatform.storage.s3.bucket") { s3.bucket }
            registry.add("fitplatform.storage.s3.access-key") { s3.accessKey }
            registry.add("fitplatform.storage.s3.secret-key") { s3.secretKey }
            registry.add("fitplatform.storage.s3.path-style") { "true" }
            registry.add("fitplatform.storage.s3.create-bucket") { "true" }
        }
    }
}
