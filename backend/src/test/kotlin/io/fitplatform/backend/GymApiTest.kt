package io.fitplatform.backend

import io.fitplatform.backend.activity.FitFixtures
import io.fitplatform.contracts.api.ApiPaths
import io.fitplatform.contracts.api.gym.GymExerciseDto
import io.fitplatform.contracts.api.gym.GymLogDto
import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.gym.SaveGymSessionRequest
import io.fitplatform.contracts.api.gym.WatchSetDto
import io.fitplatform.contracts.api.gym.WatchSetsDto
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class GymApiTest : IntegrationTest() {
    private fun log(token: String) = perform(get(ApiPaths.GYM, token)).decode<GymLogDto>().sessions
    private fun save(token: String, id: String, vararg exercises: GymExerciseDto) = perform(put(ApiPaths.activityGym(id), SaveGymSessionRequest(exercises.toList()), token))
    private val bench = GymExerciseDto("Bench press", listOf(GymSetDto(reps = 10, weightKg = 60.0), GymSetDto(reps = 8, weightKg = 62.5)))
    private val plank = GymExerciseDto("Plank", listOf(GymSetDto(seconds = 45)))

    @Test
    fun `the watch's sets are read from its file, and what you write down is kept`() {
        val token = register().accessToken
        val id = importFit(token, FitFixtures.strengthSession())
        assertEquals(
            listOf(WatchSetDto(35, 10, null, "Bench press"), WatchSetDto(35, 8, null, "Bench press"), WatchSetDto(35, 12, null, null)),
            perform(get(ApiPaths.activityWatchSets(id), token)).decode<WatchSetsDto>().sets,
        )
        assertEquals(emptyList(), log(token))
        assertEquals(200, save(token, id, bench.copy(name = " Bench press "), plank).response.status)
        assertEquals(listOf(id to listOf(bench, plank)), log(token).map { it.activityId to it.exercises })

        // A newer session comes first; the older one is changed, then emptied.
        val newer = importFit(token, FitFixtures.strengthSession(Instant.parse("2026-12-10T17:00:00Z")))
        save(token, newer, plank)
        save(token, id, bench)
        assertEquals(listOf(newer to listOf(plank), id to listOf(bench)), log(token).map { it.activityId to it.exercises })
        assertEquals(listOf(newer), save(token, id).decode<GymLogDto>().sessions.map { it.activityId })

        assertEquals(204, perform(delete(ApiPaths.ACTIVITY.replace("{id}", newer), token)).response.status)
        assertEquals(emptyList(), log(token), "gone with its activity")
    }

    @Test
    fun `sets have to make sense, and belong to a strength activity of yours`() {
        val token = register().accessToken
        val id = importFit(token, FitFixtures.strengthSession())
        fun set(set: GymSetDto) = save(token, id, GymExerciseDto("Squats", listOf(set))).response.status
        assertEquals(400, set(GymSetDto()), "neither reps nor seconds")
        assertEquals(400, set(GymSetDto(reps = 0)))
        assertEquals(400, set(GymSetDto(reps = 5, weightKg = 0.0)))
        assertEquals(400, set(GymSetDto(reps = 5, weightKg = 1001.0)))
        assertEquals(400, save(token, id, GymExerciseDto(" ", listOf(GymSetDto(reps = 5)))).response.status)
        assertEquals(400, save(token, id, GymExerciseDto("Squats", emptyList())).response.status)
        assertEquals(404, save(token, importFit(token, FitFixtures.activity()), bench).response.status, "a run")
        assertEquals(404, save(register().accessToken, id, bench).response.status, "someone else's")
        assertEquals(404, perform(get(ApiPaths.activityWatchSets(UUID.randomUUID().toString()), token)).response.status)
    }
}
