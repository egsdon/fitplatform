package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.account.DeleteAccountRequest
import io.fitplatform.contracts.api.account.ExportedActivityDto
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.error.ErrorCodes
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountApiTest : IntegrationTest() {
    @Autowired
    private lateinit var blobs: BlobStore

    private val password = "correct horse battery"

    @Test
    fun `the export has the account, each activity's data and its original file`() {
        val email = uniqueEmail()
        val token = register(email = email, password = password).accessToken
        val fit = FitFixtures.activity(FitFixtures.Spec())
        val id = importFit(token, fit)

        val res = perform(get(ApiPaths.ME_EXPORT, token)).response
        assertEquals(200, res.status)
        assertEquals("application/zip", res.contentType)
        assertTrue(res.getHeader("Content-Disposition")!!.startsWith("attachment; filename=\"fitplatform-export-"))
        val files = unzip(res.contentAsByteArray)

        assertTrue(AccountExportDto.README_FILE in files)
        val account = ContractsJson.decodeFromString(AccountExportDto.serializer(), String(files.getValue(AccountExportDto.ACCOUNT_FILE)))
        assertEquals(email, account.account.email)
        assertEquals("Test Runner", account.profile?.displayName)
        val listed = account.activities.single()
        assertEquals(id, listed.id)
        assertContentEquals(fit, files.getValue(listed.original!!), "the file as it was uploaded")
        val data = ContractsJson.decodeFromString(ExportedActivityDto.serializer(), String(files.getValue(listed.data)))
        assertEquals(id, data.activity.summary.id)
        assertEquals("Garmin Forerunner 965", data.attribution, "Garmin data keeps its attribution in the export")
        val samples = data.streams.getValue(StreamMetric.TIME_OFFSET).size
        assertTrue(samples > 100, "every sample, not a chart's worth")
        assertTrue(data.streams.values.all { it.size == samples })
    }

    @Test
    fun `deleting asks for the password, removes everything with the files, and leaves others alone`() {
        val email = uniqueEmail()
        val tokens = register(email = email, password = password)
        val userId = tokens.userId
        val id = importFit(tokens.accessToken, FitFixtures.activity(FitFixtures.Spec()))
        val key = "fit/$userId/$id.fit"
        assertNotNull(blobs.get(key))
        val other = register().accessToken
        importFit(other, FitFixtures.activity(FitFixtures.Spec()))

        val wrong = perform(post(ApiPaths.ME_DELETE, DeleteAccountRequest("not the password"), tokens.accessToken)).problem(403)
        assertEquals(ErrorCodes.INVALID_CREDENTIALS, wrong.code)
        assertNotNull(blobs.get(key), "nothing deleted")

        assertEquals(204, perform(post(ApiPaths.ME_DELETE, DeleteAccountRequest(password), tokens.accessToken)).response.status)
        assertNull(blobs.get(key), "the uploaded file is gone")
        perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).problem(401)
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(tokens.refreshToken))).problem(401)
        assertEquals(404, perform(get(ApiPaths.ME_PROFILE, tokens.accessToken)).response.status)
        assertEquals(404, perform(post(ApiPaths.ME_DELETE, DeleteAccountRequest(password), tokens.accessToken)).response.status)

        assertEquals(1, perform(get(ApiPaths.ACTIVITIES, other)).decode<ActivityPageDto>().items.size)
        // The address can be used again.
        register(email = email, password = password)
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                put(entry.name, zip.readAllBytes())
            }
        }
    }
}
