package io.fitplatform.shared.eyes

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.fitplatform.shared.film.Film

/** A run to go through again, alone or beside [friend]: both on this runner's way, each as far as they had come. */
class EyesRun private constructor(val way: EyesWay, val mine: Film, private val friend: Film?) {
    val seconds: Double get() = mine.seconds

    /** Metres along [way] after [s] seconds. */
    fun at(s: Double): Double = mine.along(s)

    fun friendAt(s: Double): Double? = friend?.along(s)

    /** How long the friend has been running after [s] seconds: at the end they stand. */
    fun friendSeconds(s: Double): Double = minOf(s, friend?.seconds ?: 0.0)

    private fun Film.along(s: Double) = (shareAt(s) ?: (s / seconds)).coerceIn(0.0, 1.0) * way.meters

    companion object {
        /** Null for a way too short to run through. */
        fun of(mine: Film, friend: Film?): EyesRun? = EyesWay.of(mine.points)?.let { EyesRun(it, mine, friend) }
    }
}

/** Where the replay of [run] is. */
@Stable
class EyesPlayer(val run: EyesRun, playing: Boolean) {
    /** Of the run, its stops left out. */
    var seconds by mutableDoubleStateOf(0.0)
        private set
    var playing by mutableStateOf(playing)
        private set

    /** [passed]: seconds since the last picture. After a pause of the whole app it goes on where it was. */
    fun forward(passed: Double) {
        seconds = minOf(run.seconds, seconds + minOf(passed, LONGEST) * SPEED)
        if (seconds >= run.seconds) playing = false
    }

    fun toggle() {
        if (!playing && seconds >= run.seconds) seconds = 0.0
        playing = !playing
    }

    fun seek(share: Float) {
        seconds = run.seconds * share.coerceIn(0f, 1f)
    }

    companion object {
        /** So many times as fast as it was run. */
        const val SPEED = 2.0
        private const val LONGEST = 0.1
    }
}
