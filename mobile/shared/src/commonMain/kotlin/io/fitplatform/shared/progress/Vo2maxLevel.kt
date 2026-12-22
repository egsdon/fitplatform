package io.fitplatform.shared.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.progress.ProgressDto
import io.fitplatform.domain.Profile
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.vo2max_excellent
import io.fitplatform.shared.resources.vo2max_fair
import io.fitplatform.shared.resources.vo2max_good
import io.fitplatform.shared.resources.vo2max_poor
import io.fitplatform.shared.resources.vo2max_superior
import kotlinx.datetime.LocalDate
import kotlinx.datetime.yearsUntil
import org.jetbrains.compose.resources.StringResource

/** How a VO2max compares with others of the same age and sex, in Garmin's five levels and colours, lowest first. */
enum class Vo2maxLevel(val color: Color, val title: StringResource) {
    POOR(Color(0xFFFF6B6B), Res.string.vo2max_poor),
    FAIR(Color(0xFFFFA24D), Res.string.vo2max_fair),
    GOOD(Color(0xFF4CCB7F), Res.string.vo2max_good),
    EXCELLENT(Color(0xFF58A9FF), Res.string.vo2max_excellent),
    SUPERIOR(Color(0xFFB98CFF), Res.string.vo2max_superior),
    ;

    companion object {
        /** Null when the table has no row for you: it covers men and women from 20 to 79. */
        fun of(value: Double, age: Int, sex: Sex): Vo2maxLevel? {
            val table = when (sex) {
                Sex.MALE -> MEN
                Sex.FEMALE -> WOMEN
                else -> return null
            }
            val from = table.getOrNull(age / 10 - 2)?.takeIf { age >= 20 } ?: return null
            return entries[from.count { value >= it }]
        }

        /** The level of the VO2max [p] shows, or of [earlier], one from its weeks. The age is from the birth date, or Garmin's own when that isn't set. */
        fun of(p: ProgressDto, me: Profile?, today: LocalDate = p.asOf, earlier: Double? = null): Vo2maxLevel? {
            val garmin = p.garminVo2max
            val value = earlier ?: (if (garmin != null) garmin.precise ?: garmin.value.toDouble() else p.vo2max.lastOrNull()?.vo2max) ?: return null
            val age = me?.birthDate?.yearsUntil(today) ?: p.garminFitnessAge?.age ?: return null
            return of(value, age, me?.sex ?: return null)
        }

        /** Where Fair, Good, Excellent and Superior start, for 20-29, 30-39 and so on to 70-79: the Cooper Institute's table, as in Garmin's manuals. */
        private val MEN = listOf(
            listOf(41.7, 45.4, 51.1, 55.4), listOf(40.5, 44.0, 48.3, 54.0), listOf(38.5, 42.4, 46.4, 52.5),
            listOf(35.6, 39.2, 43.4, 48.9), listOf(32.3, 35.5, 39.5, 45.7), listOf(29.4, 32.3, 36.7, 42.1),
        )
        private val WOMEN = listOf(
            listOf(36.1, 39.5, 43.9, 49.6), listOf(34.4, 37.8, 42.4, 47.4), listOf(33.0, 36.3, 39.7, 45.3),
            listOf(30.1, 33.0, 36.7, 41.1), listOf(27.5, 30.0, 33.0, 37.8), listOf(25.9, 28.1, 30.9, 36.7),
        )
    }
}

/** The five levels side by side, yours in its colour. */
@Composable
internal fun LevelBar(level: Vo2maxLevel, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Vo2maxLevel.entries.forEach { l ->
            Box(Modifier.weight(1f).height(6.dp).background(if (l == level) l.color else l.color.copy(alpha = 0.22f), CircleShape))
        }
    }
}
