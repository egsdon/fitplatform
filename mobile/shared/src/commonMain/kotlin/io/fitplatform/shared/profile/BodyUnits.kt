package io.fitplatform.shared.profile

import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.shared.UiText
import io.fitplatform.shared.progress.ProgressFormat
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.unit_cm
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.resources.unit_lb
import io.fitplatform.shared.resources.value_feet_inches
import io.fitplatform.shared.uiText
import kotlin.math.round
import kotlin.math.roundToInt

/** Weight and height as they are shown and picked. The server keeps kilograms and centimetres whatever is shown. */
object BodyUnits {
    const val KG_PER_LB = 0.45359237
    const val CM_PER_INCH = 2.54
    const val INCHES_PER_FOOT = 12

    /** "72.4 kg", "159.6 lb". */
    fun weight(kg: Double, units: UnitSystem): UiText = when (units) {
        UnitSystem.METRIC -> UiText.Joined(listOf(UiText.Number(ProgressFormat.decimal(kg)), uiText(Res.string.unit_kg)))
        UnitSystem.IMPERIAL -> UiText.Joined(listOf(UiText.Number(ProgressFormat.decimal(kg / KG_PER_LB)), uiText(Res.string.unit_lb)))
    }

    /** [text] as the form holds it, in kilograms: "70 kg", or "154 lb", whole as it is picked. Null while unset. */
    fun weightOf(text: String, units: UnitSystem): UiText? {
        val kg = number(text) ?: return null
        return if (units == UnitSystem.METRIC) UiText.Joined(listOf(UiText.Plain(text), uiText(Res.string.unit_kg)))
        else UiText.Joined(listOf(UiText.Number("${pounds(kg)}"), uiText(Res.string.unit_lb)))
    }

    /** [text] as the form holds it, in centimetres: "178 cm", "5 ft 10". Null while unset. */
    fun heightOf(text: String, units: UnitSystem): UiText? {
        val cm = number(text) ?: return null
        return if (units == UnitSystem.METRIC) UiText.Joined(listOf(UiText.Plain(text), uiText(Res.string.unit_cm))) else feetInches(inches(cm))
    }

    fun feetInches(inches: Int): UiText = uiText(Res.string.value_feet_inches, "${inches / INCHES_PER_FOOT}", "${inches % INCHES_PER_FOOT}")

    fun pounds(kg: Double): Int = (kg / KG_PER_LB).roundToInt()

    fun inches(cm: Double): Int = (cm / CM_PER_INCH).roundToInt()

    /** Whole pounds as the form holds them: kilograms with one decimal, which reads as the same pounds again. */
    fun kgText(pounds: Int): String = tenths(pounds * KG_PER_LB)

    fun cmText(inches: Int): String = tenths(inches * CM_PER_INCH)

    fun number(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

    private fun tenths(v: Double): String = (round(v * 10) / 10).let { if (it % 1.0 == 0.0) "${it.toInt()}" else ProgressFormat.decimal(it) }
}
