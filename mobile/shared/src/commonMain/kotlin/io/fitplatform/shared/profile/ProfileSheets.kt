package io.fitplatform.shared.profile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.fitplatform.contracts.api.profile.Sex
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FitChip
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.PickTile
import io.fitplatform.designsystem.RowLine
import io.fitplatform.designsystem.TileGrid
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.domain.ServerClock
import io.fitplatform.shared.Dates
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_cancel
import io.fitplatform.shared.resources.editor_use_name
import io.fitplatform.shared.resources.pick_use
import io.fitplatform.shared.resources.profile_birth_date
import io.fitplatform.shared.resources.profile_clear
import io.fitplatform.shared.resources.profile_height
import io.fitplatform.shared.resources.profile_name
import io.fitplatform.shared.resources.profile_sex
import io.fitplatform.shared.resources.profile_this_phone
import io.fitplatform.shared.resources.profile_time_zone
import io.fitplatform.shared.resources.profile_weight
import io.fitplatform.shared.resources.unit_cm
import io.fitplatform.shared.resources.unit_foot
import io.fitplatform.shared.resources.unit_inch
import io.fitplatform.shared.resources.unit_kg
import io.fitplatform.shared.resources.unit_lb
import io.fitplatform.shared.resources.wheel_day
import io.fitplatform.shared.resources.wheel_feet
import io.fitplatform.shared.resources.wheel_inches
import io.fitplatform.shared.resources.wheel_month
import io.fitplatform.shared.resources.wheel_tenths
import io.fitplatform.shared.resources.wheel_year
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.stringResource

/** The one thing here that has to be typed. */
@Composable
internal fun NameSheet(name: String, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf(name) }
    FitSheet(
        title = stringResource(Res.string.profile_name),
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.editor_use_name), { sheet.close { onUse(typed.trim()) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = typed.isNotBlank())
            FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, container = FitColors.Field)
        },
    ) { FitTextField(typed, { typed = it }, stringResource(Res.string.profile_name)) }
}

@Composable
internal fun SexSheet(sex: Sex, onUse: (Sex) -> Unit, onDismiss: () -> Unit) {
    FitSheet(title = stringResource(Res.string.profile_sex), onDismiss = onDismiss) { sheet ->
        TileGrid(Sex.entries.map { v -> { m: Modifier -> PickTile(sexName(v), { sheet.close { onUse(v) } }, m, selected = v == sex) } })
    }
}

/** A whole number on a wheel, with a second one for its tenths when [tenths]. [value] is as the form holds it, empty while unset. */
@Composable
internal fun NumberSheet(title: String, value: String, range: IntRange, usual: Int, unit: String?, tenths: Boolean, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val set = value.replace(',', '.').toDoubleOrNull()
    var number by remember { mutableIntStateOf(tenthsOf(set, usual)) }
    val wholes = remember { minOf(range.first, number / 10)..maxOf(range.last, number / 10) }
    val text = if (tenths && number % 10 != 0) "${number / 10}.${number % 10}" else "${number / 10}"
    val shown = listOfNotNull(text, unit).joinToString(" ")
    FitSheet(
        title = title,
        subtitle = shown,
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, shown), { sheet.close { onUse(text) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE))
            if (set != null) FitSecondaryButton(stringResource(Res.string.profile_clear), { sheet.close { onUse("") } }, container = FitColors.Field)
        },
    ) {
        val values = remember(wholes) { wholes.map { "$it" } }
        FitWheels(
            listOfNotNull(
                WheelColumn(title, values, number / 10 - wholes.first, if (tenths) "." else unit, 76.dp) { number = (wholes.first + it) * 10 + if (tenths) number % 10 else 0 },
                if (tenths) WheelColumn(stringResource(Res.string.wheel_tenths), TENTHS, number % 10, unit, 48.dp) { number = number / 10 * 10 + it } else null,
            ),
        )
    }
}

/** Your weight, in whole pounds when that is what you read; the form keeps kilograms. */
@Composable
internal fun WeightSheet(kg: String, units: UnitSystem, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val title = stringResource(Res.string.profile_weight)
    if (units == UnitSystem.METRIC) {
        NumberSheet(title, kg, 30..200, 70, stringResource(Res.string.unit_kg), tenths = true, onUse, onDismiss)
    } else {
        val pounds = BodyUnits.number(kg)?.let { "${BodyUnits.pounds(it)}" }.orEmpty()
        NumberSheet(title, pounds, 67..440, 155, stringResource(Res.string.unit_lb), tenths = false, { v -> onUse(v.toIntOrNull()?.let(BodyUnits::kgText).orEmpty()) }, onDismiss)
    }
}

/** Your height, on a wheel of feet and one of inches when that is what you read; the form keeps centimetres. */
@Composable
internal fun HeightSheet(cm: String, units: UnitSystem, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val title = stringResource(Res.string.profile_height)
    if (units == UnitSystem.METRIC) return NumberSheet(title, cm, 120..220, 175, stringResource(Res.string.unit_cm), tenths = false, onUse, onDismiss)
    val set = BodyUnits.number(cm)
    var inches by remember { mutableIntStateOf((set?.let(BodyUnits::inches) ?: 69).coerceIn(FEET.first * 12, FEET.last * 12 + 11)) }
    val shown = BodyUnits.feetInches(inches).resolve()
    FitSheet(
        title = title,
        subtitle = shown,
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, shown), { sheet.close { onUse(BodyUnits.cmText(inches)) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE))
            if (set != null) FitSecondaryButton(stringResource(Res.string.profile_clear), { sheet.close { onUse("") } }, container = FitColors.Field)
        },
    ) {
        FitWheels(
            listOf(
                WheelColumn(stringResource(Res.string.wheel_feet), FEET.map { "$it" }, inches / 12 - FEET.first, stringResource(Res.string.unit_foot), 56.dp) { inches = (FEET.first + it) * 12 + inches % 12 },
                WheelColumn(stringResource(Res.string.wheel_inches), INCHES, inches % 12, stringResource(Res.string.unit_inch), 56.dp) { inches = inches / 12 * 12 + it },
            ),
        )
    }
}

private val FEET = 3..7
private val INCHES = (0..11).map { "$it" }
private val TENTHS = (0..9).map { "$it" }

/** [value] in tenths, or [usual] while there is none. */
internal fun tenthsOf(value: Double?, usual: Int): Int = value?.let { kotlin.math.round(it * 10).toInt() } ?: (usual * 10)

/** [day] of a month, or its last one when it is shorter. */
internal fun dayOf(year: Int, month: Int, day: Int): LocalDate {
    val first = LocalDate(year, month, 1)
    return LocalDate(year, month, day.coerceAtMost(first.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).day))
}

@Composable
internal fun BirthDateSheet(date: LocalDate?, onUse: (LocalDate?) -> Unit, onDismiss: () -> Unit) {
    var born by remember { mutableStateOf(date ?: LocalDate(1995, 1, 1)) }
    val latest = remember { ServerClock.todayIn(TimeZone.currentSystemDefault()).minus(DatePeriod(years = 10)) }
    val years = remember { (1920..latest.year).toList() }
    val words = Dates.dayMonthYear(born).resolve()
    FitSheet(
        title = stringResource(Res.string.profile_birth_date),
        subtitle = words,
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.pick_use, words), { sheet.close { onUse(born) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = born <= latest)
            if (date != null) FitSecondaryButton(stringResource(Res.string.profile_clear), { sheet.close { onUse(null) } }, container = FitColors.Field)
        },
    ) {
        DateWheels(born, years) { born = it }
    }
}

@Composable
internal fun DateWheels(date: LocalDate, years: List<Int>, onChange: (LocalDate) -> Unit) {
    val days = remember { (1..31).map { "$it" } }
    val months = Month.entries.map { Dates.shortMonth(it).resolve() }
    FitWheels(
        listOf(
            WheelColumn(stringResource(Res.string.wheel_day), days, date.day - 1, width = 56.dp) { onChange(dayOf(date.year, date.month.number, it + 1)) },
            WheelColumn(stringResource(Res.string.wheel_month), months, date.month.number - 1, width = 84.dp) { onChange(dayOf(date.year, it + 1, date.day)) },
            WheelColumn(stringResource(Res.string.wheel_year), years.map { "$it" }, years.indexOf(date.year).coerceAtLeast(0), width = 84.dp) { onChange(dayOf(years[it], date.month.number, date.day)) },
        ),
    )
}

private val REGIONS = listOf("Europe", "America", "Asia", "Africa", "Australia", "Pacific", "Atlantic", "Indian")

/** This phone's time zone in one tap, or a part of the world and a city in it. */
@Composable
internal fun TimeZoneSheet(zone: String, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val device = remember { TimeZone.currentSystemDefault().id }
    val names = rememberZones()
    val zones = remember(names) { TimeZone.availableZoneIds.filter { it.substringBefore('/') in REGIONS }.groupBy { it.substringBefore('/') }.mapValues { (_, v) -> names.toPick(v) } }
    var region by remember { mutableStateOf(zone.substringBefore('/').takeIf { it in zones } ?: REGIONS.first()) }
    FitSheet(title = stringResource(Res.string.profile_time_zone), subtitle = names.name(zone), onDismiss = onDismiss, draggable = false, buttons = { sheet ->
        FitSecondaryButton(stringResource(Res.string.action_cancel), { sheet.close() }, Modifier.weight(1f), container = FitColors.Field)
    }) { sheet ->
        PickTile(names.name(device), { sheet.close { onUse(device) } }, Modifier.fillMaxWidth(), label = stringResource(Res.string.profile_this_phone), selected = device == zone)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            REGIONS.filter { it in zones }.forEach { r -> FitChip(r, r == region, { region = r }, container = FitColors.Field) }
        }
        LazyColumn(Modifier.fillMaxWidth().height(260.dp).padding(top = 8.dp)) {
            items(zones[region].orEmpty(), key = { it.toString() }) { z ->
                FitRow(z.name, onClick = { sheet.close { ZoneCountry.pick(z); onUse(z.id) } })
                RowLine()
            }
        }
    }
}
