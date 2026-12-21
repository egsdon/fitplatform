package io.fitplatform.shared.shoes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.activity.ActivityShoeDto
import io.fitplatform.contracts.api.activity.ShoeDto
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.FieldError
import io.fitplatform.designsystem.FitColors
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitRow
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.FitSheet
import io.fitplatform.designsystem.FitTextField
import io.fitplatform.designsystem.FitWheels
import io.fitplatform.designsystem.RowsCard
import io.fitplatform.designsystem.SectionTitle
import io.fitplatform.designsystem.SmallNote
import io.fitplatform.designsystem.WheelColumn
import io.fitplatform.contracts.units.Units
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.activity_shoe
import io.fitplatform.shared.resources.activity_shoe_none
import io.fitplatform.shared.resources.shoe_add
import io.fitplatform.shared.resources.shoe_add_button
import io.fitplatform.shared.resources.shoe_already
import io.fitplatform.shared.resources.shoe_back_in_use
import io.fitplatform.shared.resources.shoe_default
import io.fitplatform.shared.resources.shoe_delete
import io.fitplatform.shared.resources.shoe_delete_sure
import io.fitplatform.shared.resources.shoe_for_new_runs
import io.fitplatform.shared.resources.shoe_make_default
import io.fitplatform.shared.resources.shoe_name
import io.fitplatform.shared.resources.shoe_none_yet
import io.fitplatform.shared.resources.shoe_retire
import io.fitplatform.shared.resources.shoe_retired
import io.fitplatform.shared.resources.shoe_runs
import io.fitplatform.shared.resources.shoes_heading
import io.fitplatform.shared.resources.profile_kilometres
import io.fitplatform.shared.resources.profile_miles
import io.fitplatform.shared.ui.TestTags
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Profile's "Shoes": the pairs in use with how far each has gone, then the retired ones. */
@Composable
internal fun ShoesPart(units: UnitSystem, vm: ShoesViewModel = koinViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.testTag(TestTags.PROFILE_SHOES)) {
        SectionTitle(stringResource(Res.string.shoes_heading))
        RowsCard(
            s.inUse.map { shoe -> @Composable { ShoeRow(shoe, units) { openId = shoe.id } } } +
                @Composable { FitRow(stringResource(Res.string.shoe_add), Modifier.testTag(TestTags.SHOE_ADD), icon = FitIcons.Plus, onClick = { adding = true }) },
        )
        if (s.shoes.isEmpty()) SmallNote(stringResource(Res.string.shoe_none_yet), Modifier.padding(top = 10.dp))
        if (s.retired.isNotEmpty()) {
            SmallNote(stringResource(Res.string.shoe_retired), Modifier.padding(top = 16.dp, bottom = 8.dp))
            RowsCard(s.retired.map { shoe -> @Composable { ShoeRow(shoe, units) { openId = shoe.id } } })
        }
        s.error?.let { FieldError(it) }
    }
    if (adding) AddShoeSheet(units, vm::add) { adding = false }
    s.shoes.firstOrNull { it.id == openId }?.let { shoe -> ShoeSheet(shoe, units, vm) { openId = null } }
}

@Composable
private fun ShoeRow(shoe: ShoeDto, units: UnitSystem, onClick: () -> Unit) = FitRow(
    shoe.name,
    remark = if (shoe.isDefault) stringResource(Res.string.shoe_for_new_runs) else null,
    value = distance(shoe.distanceM, units),
    onClick = onClick,
)

/** "412 km", or "0 km" for a new pair. */
@Composable
private fun distance(meters: Double, units: UnitSystem): String =
    (ActivityFormat.distanceRound(meters, units) ?: ActivityFormat.distanceUnit(0, units)).resolve()

/** A name, typed; what it has already run, picked. */
@Composable
private fun AddShoeSheet(units: UnitSystem, onAdd: (String, Double) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var already by remember { mutableIntStateOf(0) }
    val unit = stringResource(if (units == UnitSystem.IMPERIAL) Res.string.profile_miles else Res.string.profile_kilometres)
    val perUnit = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM
    val steps = remember { (0..ALREADY_MAX step ALREADY_STEP).toList() }
    val ok = name.trim().length in 1..ShoesViewModel.MAX_NAME
    FitSheet(
        title = stringResource(Res.string.shoe_add),
        onDismiss = onDismiss,
        draggable = false,
        buttons = { sheet ->
            FitPrimaryButton(stringResource(Res.string.shoe_add_button), { sheet.close { onAdd(name, already * perUnit) } }, Modifier.weight(1f).testTag(TestTags.PICK_USE), enabled = ok)
        },
    ) {
        FitTextField(name, { name = it.take(ShoesViewModel.MAX_NAME) }, stringResource(Res.string.shoe_name), Modifier.testTag(TestTags.SHOE_NAME))
        SmallNote(stringResource(Res.string.shoe_already), Modifier.padding(top = 18.dp, bottom = 4.dp))
        FitWheels(listOf(WheelColumn(stringResource(Res.string.shoe_already), steps.map { "$it" }, steps.indexOf(already).coerceAtLeast(0), unit, 96.dp) { already = steps[it] }))
    }
}

/** One pair: new runs get it, retire it, or delete it (its runs stay). */
@Composable
private fun ShoeSheet(shoe: ShoeDto, units: UnitSystem, vm: ShoesViewModel, onDismiss: () -> Unit) {
    var sure by remember(shoe.id) { mutableStateOf(false) }
    FitSheet(
        title = shoe.name,
        subtitle = "${distance(shoe.distanceM, units)} · ${pluralStringResource(Res.plurals.shoe_runs, shoe.runs, shoe.runs)}",
        onDismiss = onDismiss,
        buttons = { sheet ->
            FitSecondaryButton(
                stringResource(if (sure) Res.string.shoe_delete_sure else Res.string.shoe_delete),
                { if (sure) sheet.close { vm.delete(shoe.id) } else sure = true },
                Modifier.weight(1f),
                container = FitColors.Field,
            )
        },
    ) { sheet ->
        RowsCard(
            listOfNotNull(
                if (!shoe.retired && !shoe.isDefault) ({ FitRow(stringResource(Res.string.shoe_make_default), onClick = { sheet.close { vm.makeDefault(shoe.id) } }) }) else null,
                {
                    FitRow(
                        stringResource(if (shoe.retired) Res.string.shoe_back_in_use else Res.string.shoe_retire),
                        onClick = { sheet.close { vm.retire(shoe.id, !shoe.retired) } },
                    )
                },
            ),
        )
        if (shoe.isDefault) SmallNote(stringResource(Res.string.shoe_default), Modifier.padding(top = 10.dp))
    }
}

/** On a run: the shoe it was done in. Shown once there are shoes, or when one is set. */
@Composable
internal fun ActivityShoe(current: ActivityShoeDto?, shoes: List<ShoeDto>, onPick: (String?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val none = stringResource(Res.string.activity_shoe_none)
    RowsCard(listOf { FitRow(stringResource(Res.string.activity_shoe), Modifier.testTag(TestTags.ACTIVITY_SHOE), value = current?.name ?: none, onClick = { picking = true }) })
    if (picking) {
        // In use, and the one set even if retired since.
        val options = shoes.filter { !it.retired || it.id == current?.shoeId }
        FitSheet(title = stringResource(Res.string.activity_shoe), subtitle = current?.name ?: none, onDismiss = { picking = false }) { sheet ->
            RowsCard(
                options.map { shoe ->
                    @Composable {
                        FitRow(shoe.name, onClick = { sheet.close { if (shoe.id != current?.shoeId) onPick(shoe.id) } }, trailing = { Chosen(shoe.id == current?.shoeId) })
                    }
                } + @Composable { FitRow(none, onClick = { sheet.close { if (current != null) onPick(null) } }, trailing = { Chosen(current == null) }) },
            )
        }
    }
}

/** A tick on the one chosen; no arrow, as nothing opens. */
@Composable
private fun Chosen(chosen: Boolean) {
    if (chosen) Icon(FitIcons.Check, null, Modifier.size(20.dp), tint = FitColors.White)
}

private const val ALREADY_MAX = 2000
private const val ALREADY_STEP = 10
