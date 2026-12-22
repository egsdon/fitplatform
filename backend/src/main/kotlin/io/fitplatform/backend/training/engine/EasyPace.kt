package io.fitplatform.backend.training.engine

/** A run's middle pace in zone 2, in seconds per km, and how many seconds it was there. */
data class EasyRun(val secondsPerKm: Double, val seconds: Double)

/** A run's samples, one entry each: seconds from the start, beats per minute and meters per second (NaN where missing). */
class PaceSamples(val time: DoubleArray, val hr: DoubleArray, val speed: DoubleArray)

/**
 * The pace someone's easy runs go at: what they ran while their heart was in zone 2. CALCULATED from measured samples.
 *
 * Only runs that were mostly easy count, as heart rate lags behind in repeats: the jog after a fast one still reads
 * high, and its start still low. The first minutes are left out for the same reason. Each run gives its middle pace,
 * and the answer is the middle one of those, so one long or odd run doesn't decide it.
 */
object EasyPace {
    const val SETTLE_SECONDS = 300
    const val MIN_RUN_SECONDS = 300
    const val MIN_TOTAL_SECONDS = 1200

    /** Slower than this is walking or standing. */
    const val MIN_SPEED = 1.5
    private const val MAX_GAP = 10

    /** Seconds per km, or null when there is too little easy running. [from] and [until]: zone 2 in beats per minute. */
    fun of(runs: List<PaceSamples>, from: Int, until: Int): Double? = middle(runs.mapNotNull { run(it, from, until) })

    /** The middle pace of [easy] runs; null when they are too short together. */
    fun middle(easy: List<EasyRun>): Double? {
        if (easy.sumOf { it.seconds } < MIN_TOTAL_SECONDS) return null
        val paces = easy.map { it.secondsPerKm }.sorted()
        return (paces[(paces.size - 1) / 2] + paces[paces.size / 2]) / 2
    }

    /** How the run went in zone 2; null for one that wasn't mostly easy. */
    fun run(run: PaceSamples, from: Int, until: Int): EasyRun? {
        val inZone = mutableListOf<Pair<Double, Double>>()
        var easy = 0.0
        var all = 0.0
        for (i in 1 until minOf(run.time.size, run.hr.size, run.speed.size)) {
            val seconds = run.time[i] - run.time[i - 1]
            val (hr, speed) = run.hr[i] to run.speed[i]
            // Comparisons with a missing value are false.
            if (!(run.time[i] >= SETTLE_SECONDS && seconds > 0 && seconds <= MAX_GAP && speed >= MIN_SPEED && hr > 0)) continue
            all += seconds
            if (hr < until) easy += seconds
            if (hr >= from && hr < until) inZone += speed to seconds
        }
        val total = inZone.sumOf { it.second }
        if (total < MIN_RUN_SECONDS || easy < all / 2) return null
        inZone.sortBy { it.first }
        var passed = 0.0
        return EasyRun(1000 / inZone.first { passed += it.second; passed >= total / 2 }.first, total)
    }
}
