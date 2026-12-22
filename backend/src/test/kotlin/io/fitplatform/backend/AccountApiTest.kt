package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.storage.BlobStore
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.ContractsJson
import io.fitplatform.contracts.api.account.AccountDto
import io.fitplatform.contracts.api.account.AccountExportDto
import io.fitplatform.contracts.api.account.ChangePasswordRequest
import io.fitplatform.contracts.api.account.DeleteAccountRequest
import io.fitplatform.contracts.api.account.ExportedActivityDto
import io.fitplatform.contracts.api.account.UpdateAccountRequest
import io.fitplatform.contracts.api.activity.ActivityPageDto
import io.fitplatform.contracts.api.activity.StreamMetric
import io.fitplatform.contracts.api.auth.LoginRequest
import io.fitplatform.contracts.api.auth.RefreshRequest
import io.fitplatform.contracts.api.auth.TokenResponse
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
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders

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

    @Test
    fun `the phone number is kept as typed, checked, and taken away again`() {
        val email = uniqueEmail()
        val token = register(email = email, password = password).accessToken
        val first = perform(get(ApiPaths.ME_ACCOUNT, token)).decode<AccountDto>()
        assertEquals(email, first.email)
        assertNull(first.phone)

        assertEquals("+383 44 123 456", perform(put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest(" +383 44 123 456 "), token)).decode<AccountDto>().phone)
        val wrong = perform(put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest("call me"), token)).problem(400)
        assertEquals("phone", wrong.fieldErrors.single().field)
        assertEquals("+383 44 123 456", perform(get(ApiPaths.ME_ACCOUNT, token)).decode<AccountDto>().phone)
        assertNull(perform(put(ApiPaths.ME_ACCOUNT, UpdateAccountRequest(""), token)).decode<AccountDto>().phone)
    }

    @Test
    fun `changing the password needs the old one and signs out the other devices only`() {
        val email = uniqueEmail()
        val here = register(email = email, password = password)
        val there = perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).decode<TokenResponse>()
        val fresh = "a new battery staple"

        val wrong = perform(post(ApiPaths.ME_PASSWORD, ChangePasswordRequest("not it", fresh, here.refreshToken), here.accessToken)).problem(403)
        assertEquals(ErrorCodes.INVALID_CREDENTIALS, wrong.code)
        val short = perform(post(ApiPaths.ME_PASSWORD, ChangePasswordRequest(password, "short", here.refreshToken), here.accessToken)).problem(400)
        assertEquals("newPassword", short.fieldErrors.single().field)
        perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).decode<TokenResponse>()

        assertEquals(204, perform(post(ApiPaths.ME_PASSWORD, ChangePasswordRequest(password, fresh, here.refreshToken), here.accessToken)).response.status)
        perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, password))).problem(401)
        perform(post(ApiPaths.AUTH_LOGIN, LoginRequest(email, fresh))).decode<TokenResponse>()
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(there.refreshToken))).problem(401)
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(here.refreshToken))).decode<TokenResponse>()
    }

    @Test
    fun `a profile picture is stored, replaced, exported and removed with its files`() {
        val email = uniqueEmail()
        val tokens = register(email = email, password = password)
        val token = tokens.accessToken
        fun set(bytes: ByteArray) = perform(
            MockMvcRequestBuilders.multipart(ApiPaths.ME_PHOTO)
                .file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "p.jpg", "image/jpeg", bytes)).header("Authorization", "Bearer $token"),
        )
        perform(get(ApiPaths.ME_PHOTO, token)).problem(404)
        set("<svg/>".toByteArray()).problem(400)
        set(testJpeg(side = 2049)).problem(400)

        val first = testJpeg(side = 64)
        assertEquals(204, set(first).response.status)
        val got = perform(get(ApiPaths.ME_PHOTO, token)).response
        assertEquals("image/jpeg", got.contentType)
        assertContentEquals(first, got.contentAsByteArray)
        val tag = got.getHeader("ETag")!!
        assertEquals(304, perform(get(ApiPaths.ME_PHOTO, token).header("If-None-Match", tag)).response.status)
        val firstKey = "photo/${tokens.userId}/${tag.trim('"')}.jpg"
        assertNotNull(blobs.get(firstKey))
        perform(get(ApiPaths.ME_PHOTO, register().accessToken)).problem(404)

        val second = testJpeg(side = 80)
        assertEquals(204, set(second).response.status)
        assertNull(blobs.get(firstKey), "the picture before is gone")
        val now = perform(get(ApiPaths.ME_PHOTO, token).header("If-None-Match", tag)).response
        assertContentEquals(second, now.contentAsByteArray)
        assertContentEquals(second, unzip(perform(get(ApiPaths.ME_EXPORT, token)).response.contentAsByteArray)[AccountExportDto.PHOTO_FILE])

        val remove = MockMvcRequestBuilders.delete(ApiPaths.ME_PHOTO).header("Authorization", "Bearer $token")
        assertEquals(204, perform(remove).response.status)
        perform(get(ApiPaths.ME_PHOTO, token)).problem(404)
        assertEquals(204, perform(remove).response.status)

        // Deleting the account takes the picture's file too.
        set(first)
        val key = "photo/${tokens.userId}/${perform(get(ApiPaths.ME_PHOTO, token)).response.getHeader("ETag")!!.trim('"')}.jpg"
        assertNotNull(blobs.get(key))
        perform(post(ApiPaths.ME_DELETE, DeleteAccountRequest(password), token))
        assertNull(blobs.get(key))
    }

    @Test
    fun `someone else's refresh token keeps no session`() {
        val email = uniqueEmail()
        val mine = register(email = email, password = password)
        val other = register()
        assertEquals(204, perform(post(ApiPaths.ME_PASSWORD, ChangePasswordRequest(password, "a new battery staple", other.refreshToken), mine.accessToken)).response.status)
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(mine.refreshToken))).problem(401)
        perform(post(ApiPaths.AUTH_REFRESH, RefreshRequest(other.refreshToken))).decode<TokenResponse>()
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
