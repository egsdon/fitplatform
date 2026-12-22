package io.fitplatform.shared.gym

import io.fitplatform.contracts.api.gym.GymSetDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.UiText
import io.fitplatform.shared.joinedBy
import io.fitplatform.shared.profile.BodyUnits
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.gym_set
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.resources.unit_lb
import io.fitplatform.shared.resources.value_reps
import io.fitplatform.shared.resources.value_seconds
import io.fitplatform.shared.uiText
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

object GymFormat {
    /** What follows the whole number on the weight wheel, in quarters of a kilogram or halves of a pound. */
    fun fractions(units: UnitSystem): List<Int> = if (units == UnitSystem.IMPERIAL) listOf(0, 50) else listOf(0, 25, 50, 75)

    fun shown(kg: Double, units: UnitSystem): Double = if (units == UnitSystem.IMPERIAL) kg / BodyUnits.KG_PER_LB else kg

    fun kg(shown: Double, units: UnitSystem): Double = if (units == UnitSystem.IMPERIAL) shown * BodyUnits.KG_PER_LB else shown

    /** "60", "62.5", "11.25": no more decimals than there are. */
    fun number(v: Double): String {
        val hundredths = round(abs(v) * 100).toLong()
        val part = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
        return "${hundredths / 100}" + if (part.isEmpty()) "" else ".$part"
    }

    /** "60 kg", "135 lb". */
    fun weight(kg: Double, units: UnitSystem): UiText =
        UiText.Joined(listOf(UiText.Number(number(shown(kg, units))), uiText(if (units == UnitSystem.IMPERIAL) Res.string.unit_lb else Res.string.unit_kg)))

    /** "60 kg × 10", "10 reps", "45 s", "24 kg, 45 s". */
    fun set(s: GymSetDto, units: UnitSystem): UiText {
        val weight = s.weightKg?.let { weight(it, units) }
        val reps = s.reps
        return when {
            reps != null && weight != null -> uiText(Res.string.gym_set, weight, "$reps")
            reps != null -> uiText(Res.string.value_reps, reps)
            else -> listOfNotNull(weight, uiText(Res.string.value_seconds, s.seconds ?: 0)).joinedBy(", ")
        }
    }

    /** Sets in one line, a weight said once: "60 kg × 10, 10, 8, 62.5 kg × 6". */
    fun sets(sets: List<GymSetDto>, units: UnitSystem): UiText {
        val parts = mutableListOf<UiText>()
        sets.forEachIndexed { i, s ->
            val before = sets.getOrNull(i - 1)
            val again = before != null && s.weightKg == before.weightKg && s.reps != null && before.reps != null && s.weightKg != null
            parts += if (again) UiText.Plain("${s.reps}") else set(s, units)
        }
        return parts.joinedBy(", ")
    }

    /** The whole number and its fraction on the wheels nearest to [kg]. */
    fun onWheels(kg: Double?, units: UnitSystem): Pair<Int, Int> {
        val v = shown(kg ?: 0.0, units)
        val steps = fractions(units)
        val nearest = round(v * steps.size) / steps.size
        val whole = floor(nearest).toInt()
        return whole to steps[((nearest - whole) * steps.size).toInt()]
    }
}
