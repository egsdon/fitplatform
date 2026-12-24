package io.fitplatform.backend.safety

import io.fitplatform.backend.IntegrationTest
import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.backend.decode
import io.fitplatform.backend.get
import io.fitplatform.backend.post
import io.fitplatform.backend.postAction
import io.fitplatform.backend.testJpeg
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.activity.NewShoeRequest
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.plan.CreatePlanDraftRequest
import io.fitplatform.contracts.api.plan.PlanDto
import io.fitplatform.contracts.api.plan.TrainingGoal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

/** Knowing an id is never enough. Goes over every address there is, so that a new one is tried too. */
class StrangerTest : IntegrationTest() {
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private lateinit var mappings: RequestMappingHandlerMapping

    @Test
    fun `nobody reads or changes what is someone else's`() {
        val owner = register().accessToken
        val run = importFit(owner, FitFixtures.activity())
        val shoe = perform(post(ApiPaths.ME_SHOES, NewShoeRequest("Mine"), owner)).decode<ShoeDto>().id
        val request = CreatePlanDraftRequest(
            goal = TrainingGoal.GENERAL_FITNESS, weeks = 6, runDaysPerWeek = 4, restDays = listOf(1, 5), currentWeeklySeconds = 3 * 3600, longestRecentRunSeconds = 75 * 60,
        )
        val plan = perform(post(ApiPaths.PLAN_DRAFTS, request, owner)).decode<PlanDto>()
        assertEquals(200, perform(postAction(ApiPaths.planApprove(plan.summary.id), owner)).response.status)
        val workout = plan.weeks.flatMap { it.workouts }.first().id
        val ids = mapOf(
            "${ApiPaths.BASE}/activities/" to run, "${ApiPaths.ME_SHOES}/" to shoe, "${ApiPaths.PLANS}/" to plan.summary.id, "${ApiPaths.BASE}/plan-history/" to plan.summary.id,
            "${ApiPaths.SCHEDULED_WORKOUTS}/" to workout,
        )
        fun mine() = listOf(ApiPaths.activity(run), ApiPaths.ME_SHOES, ApiPaths.plan(plan.summary.id), ApiPaths.scheduledWorkout(workout))
            .map { perform(get(it, owner)).also { r -> assertEquals(200, r.response.status, it) }.response.contentAsString }

        val before = mine()
        val stranger = register().accessToken
        // Valid for each, so that a refusal is about whose it is.
        val bodies = mapOf(
            "PUT /activities/{id}" to """{"name":"Taken"}""", "PUT /activities/{id}/gym" to """{"exercises":[]}""", "PUT /activities/{id}/shoe" to """{}""",
            "PATCH /me/shoes/{id}" to """{"name":"Taken"}""", "PUT /plans/{id}/strength" to """{"perWeek":1}""", "POST /plans/{id}/reshape" to """{"runDaysPerWeek":3}""", "PUT /scheduled-workouts/{id}/feeling" to """{"feeling":"HARD"}""", "PUT /plans/{id}/letter" to """{"text":"Taken"}""",
            "POST /plans/{id}/letter" to """{"text":"Taken"}""", "PATCH /scheduled-workouts/{id}" to """{"scheduledOn":"2027-01-01"}""",
            "POST /scheduled-workouts/{id}/match" to """{"activityId":"$run"}""", "POST /scheduled-workouts/{id}/decline" to """{"activityId":"$run"}""",
        )
        var tried = 0
        val wrong = mutableListOf<String>()
        for (info in mappings.handlerMethods.keys) for (pattern in info.patternValues) {
            val id = ids.entries.firstOrNull { pattern.startsWith(it.key) && "{id}" in pattern }?.value ?: continue
            val path = pattern.replace("{id}", id).replace("{photo}", run)
            for (method in info.methodsCondition.methods) {
                val name = "$method ${pattern.removePrefix(ApiPaths.BASE)}"
                val builder = if (pattern.endsWith("/photos") && "$method" == "POST") {
                    MockMvcRequestBuilders.multipart(path).file(MockMultipartFile(ApiPaths.IMPORT_FILE_PART, "a.jpg", "image/jpeg", testJpeg()))
                } else {
                    MockMvcRequestBuilders.request(HttpMethod.valueOf("$method"), path).apply { bodies[name]?.let { contentType(MediaType.APPLICATION_JSON).content(it) } }
                }
                val status = perform(builder.header("Authorization", "Bearer $stranger").header("If-Match", "\"1\"")).response.status
                tried++
                if (status != 404) wrong += "$name: $status"
            }
        }
        assertEquals(emptyList(), wrong)
        assertTrue(tried >= 25, "only $tried addresses tried")
        assertEquals(before, mine())
    }
}
