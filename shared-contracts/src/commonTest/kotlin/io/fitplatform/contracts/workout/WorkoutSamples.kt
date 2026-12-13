package io.fitplatform.contracts.workout

import io.fitplatform.contracts.api.activity.Sport

/** The brief's example, as written in docs/03-api-contracts.md §3.6. */
internal object WorkoutSamples {
    val intervalsJson = """
        {
          "schemaVersion": 1,
          "sport": "RUNNING",
          "name": "6×1 km @ 4:20",
          "steps": [
            { "type": "STEP", "intent": "WARMUP",
              "duration": { "type": "TIME", "seconds": 600 },
              "target": { "type": "HEART_RATE_ZONE", "zone": 2 } },
            { "type": "REPEAT", "count": 6, "steps": [
              { "type": "STEP", "intent": "ACTIVE",
                "duration": { "type": "DISTANCE", "meters": 1000 },
                "target": { "type": "PACE", "secondsPerKm": 260, "toleranceSeconds": 5 } },
              { "type": "STEP", "intent": "RECOVERY",
                "duration": { "type": "TIME", "seconds": 120 },
                "target": { "type": "OPEN" } }
            ]},
            { "type": "STEP", "intent": "COOLDOWN",
              "duration": { "type": "TIME", "seconds": 600 },
              "target": { "type": "OPEN" } }
          ]
        }
    """.trimIndent()

    val intervals = WorkoutDefinition(
        sport = Sport.RUNNING,
        name = "6×1 km @ 4:20",
        steps = listOf(
            WorkoutStep.Single(StepIntent.WARMUP, StepDuration.Time(600), StepTarget.HeartRateZone(2)),
            WorkoutStep.Repeat(
                6,
                listOf(
                    WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Distance(1000), StepTarget.Pace(260, 5)),
                    WorkoutStep.Single(StepIntent.RECOVERY, StepDuration.Time(120)),
                ),
            ),
            WorkoutStep.Single(StepIntent.COOLDOWN, StepDuration.Time(600)),
        ),
    )

    fun running(vararg steps: WorkoutStep) = WorkoutDefinition(sport = Sport.RUNNING, name = "Test", steps = steps.toList())

    fun easy(seconds: Int = 600) = WorkoutStep.Single(StepIntent.ACTIVE, StepDuration.Time(seconds), StepTarget.HeartRateZone(2))
}
