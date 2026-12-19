package io.fitplatform.shared.coach

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.fitplatform.contracts.api.coach.AthleteSnapshotDto
import io.fitplatform.contracts.api.coach.CoachProposalDto
import io.fitplatform.contracts.api.coach.ProposalStatus
import io.fitplatform.contracts.api.coach.Provenance
import io.fitplatform.contracts.api.coach.SnapshotFact
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.designsystem.EmptyState
import io.fitplatform.designsystem.FitCard
import io.fitplatform.designsystem.FitIcons
import io.fitplatform.designsystem.FitPrimaryButton
import io.fitplatform.designsystem.FitSecondaryButton
import io.fitplatform.designsystem.MessageBanner
import io.fitplatform.designsystem.SectionHeader
import io.fitplatform.shared.activities.ActivityFormat
import io.fitplatform.shared.calendar.TrainingFormat
import io.fitplatform.shared.resolve
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.action_dismiss
import io.fitplatform.shared.resources.action_try_again
import io.fitplatform.shared.resources.coach_age
import io.fitplatform.shared.resources.coach_all_not_known
import io.fitplatform.shared.resources.coach_apply
import io.fitplatform.shared.resources.coach_based_on
import io.fitplatform.shared.resources.coach_compliance
import io.fitplatform.shared.resources.coach_done
import io.fitplatform.shared.resources.coach_error_message
import io.fitplatform.shared.resources.coach_error_title
import io.fitplatform.shared.resources.coach_everything_told
import io.fitplatform.shared.resources.coach_fatigue
import io.fitplatform.shared.resources.coach_fitness
import io.fitplatform.shared.resources.coach_form
import io.fitplatform.shared.resources.coach_heart_rate
import io.fitplatform.shared.resources.coach_height
import io.fitplatform.shared.resources.coach_it_proposes
import io.fitplatform.shared.resources.coach_load_all
import io.fitplatform.shared.resources.coach_load_last_week
import io.fitplatform.shared.resources.coach_load_note
import io.fitplatform.shared.resources.coach_load_this_week
import io.fitplatform.shared.resources.coach_load_weeks_ago
import io.fitplatform.shared.resources.coach_longest_run_distance
import io.fitplatform.shared.resources.coach_longest_run_time
import io.fitplatform.shared.resources.coach_lthr
import io.fitplatform.shared.resources.coach_max_hr
import io.fitplatform.shared.resources.coach_must_not_use
import io.fitplatform.shared.resources.coach_no_review
import io.fitplatform.shared.resources.coach_none_planned
import io.fitplatform.shared.resources.coach_not_connected_text
import io.fitplatform.shared.resources.coach_not_connected_title
import io.fitplatform.shared.resources.coach_not_known
import io.fitplatform.shared.resources.coach_planned_workouts
import io.fitplatform.shared.resources.coach_race
import io.fitplatform.shared.resources.coach_records_races
import io.fitplatform.shared.resources.coach_resting_hr
import io.fitplatform.shared.resources.coach_result_line
import io.fitplatform.shared.resources.coach_review_my_week
import io.fitplatform.shared.resources.coach_reviewing
import io.fitplatform.shared.resources.coach_running_note
import io.fitplatform.shared.resources.coach_running_weeks
import io.fitplatform.shared.resources.coach_runs_a_week
import io.fitplatform.shared.resources.coach_sex
import io.fitplatform.shared.resources.coach_subtitle
import io.fitplatform.shared.resources.coach_threshold_pace
import io.fitplatform.shared.resources.coach_training_load
import io.fitplatform.shared.resources.coach_unknown_description
import io.fitplatform.shared.resources.coach_value_not_known
import io.fitplatform.shared.resources.coach_vo2max_estimate
import io.fitplatform.shared.resources.coach_vo2max_watch
import io.fitplatform.shared.resources.coach_weekly_review
import io.fitplatform.shared.resources.coach_weeks_with_running
import io.fitplatform.shared.resources.coach_weight
import io.fitplatform.shared.resources.coach_what_it_knows
import io.fitplatform.shared.resources.coach_written_by
import io.fitplatform.shared.resources.coach_you
import io.fitplatform.shared.resources.coach_zone2_pace_before
import io.fitplatform.shared.resources.coach_zone2_pace_last
import io.fitplatform.shared.resources.coach_zones
import io.fitplatform.shared.resources.coach_zones_note
import io.fitplatform.shared.resources.tab_coach
import io.fitplatform.shared.ui.GarminDerivedNote
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The Coach tab: the weekly review and its proposals, then everything the coach is told about you and what is missing. */
@Composable
fun CoachScreen() {
    val vm = koinViewModel<CoachViewModel>()
    val s by vm.state.collectAsStateWithLifecycle()

    // Fetched again when you come back to the tab: a run uploaded meanwhile changes it.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (shownBefore) vm.refresh() else shownBefore = true
        onPauseOrDispose { }
    }

    TabPage(title = stringResource(Res.string.tab_coach), subtitle = stringResource(Res.string.coach_subtitle)) {
        val snapshot = s.snapshot
        if (snapshot?.garminSourced == true) GarminDerivedNote()
        s.error?.let { MessageBanner(it, isError = true) }
        Review(s, onReview = vm::review, onApply = vm::apply, onDismiss = vm::dismiss)
        when {
            snapshot != null -> Snapshot(snapshot, s.units)
            s.loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> EmptyState(
                icon = FitIcons.Coach,
                title = stringResource(Res.string.coach_error_title),
                message = stringResource(Res.string.coach_error_message),
                action = { FitPrimaryButton(text = stringResource(Res.string.action_try_again), onClick = vm::refresh) },
            )
        }
    }
}

@Composable
private fun ColumnScope.Snapshot(s: AthleteSnapshotDto, units: UnitSystem) {
    SectionHeader(stringResource(Res.string.coach_what_it_knows))
    FitCard(Modifier.testTag(TestTags.COACH_SNAPSHOT)) {
        Text(stringResource(Res.string.coach_everything_told), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(Res.string.coach_must_not_use),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Provenance.entries.forEach { p ->
                val source = CoachFormat.source(p).resolve()
                val meaning = CoachFormat.sourceMeaning(p).resolve()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clearAndSetSemantics { contentDescription = "$source: $meaning" },
                ) {
                    SourcePill(p)
                    Text(meaning, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    SectionHeader(pluralStringResource(Res.plurals.coach_running_weeks, s.running.weeks.size, s.running.weeks.size))
    FitCard {
        s.running.weeks.asReversed().forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(TrainingFormat.range(w.startsOn, w.startsOn.plus(DatePeriod(days = 6))).resolve(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.4f))
                Text(CoachFormat.weekLine(w, units).resolve(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
            }
            listOfNotNull(w.seconds.note, w.meters.note).distinct().forEach { Note(it) }
        }
        Note(stringResource(Res.string.coach_running_note))
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Fact(stringResource(Res.string.coach_weeks_with_running), s.running.weeksWithRunning, FactKind.COUNT, units)
        Fact(stringResource(Res.string.coach_runs_a_week), s.running.runsPerWeek, FactKind.DECIMAL, units)
        Fact(stringResource(Res.string.coach_longest_run_time), s.running.longestRunSeconds, FactKind.SECONDS, units)
        Fact(stringResource(Res.string.coach_longest_run_distance), s.running.longestRunMeters, FactKind.METERS, units)
        Fact(stringResource(Res.string.coach_zone2_pace_last), s.running.zone2PaceSecondsPerKm, FactKind.PACE, units)
        Fact(stringResource(Res.string.coach_zone2_pace_before), s.running.zone2PacePreviousSecondsPerKm, FactKind.PACE, units)
        Fact(stringResource(Res.string.coach_vo2max_estimate), s.running.vo2maxEstimate, FactKind.DECIMAL, units)
        Fact(stringResource(Res.string.coach_threshold_pace), s.running.thresholdPaceSecondsPerKm, FactKind.PACE, units)
        Fact(stringResource(Res.string.coach_vo2max_watch), s.running.vo2maxDevice, FactKind.DECIMAL, units)
    }

    SectionHeader(stringResource(Res.string.coach_heart_rate))
    FitCard {
        Fact(stringResource(Res.string.coach_max_hr), s.heart.maxHr, FactKind.BPM, units)
        Fact(stringResource(Res.string.coach_resting_hr), s.heart.restingHr, FactKind.BPM, units)
        if (s.heart.zones.isNotEmpty()) {
            Text(stringResource(Res.string.coach_zones), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                s.heart.zones.forEach { z ->
                    Text("${z.zone}: ${z.minBpm}–${z.maxBpm}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Note(stringResource(Res.string.coach_zones_note))
        }
        Fact(stringResource(Res.string.coach_lthr), s.heart.lactateThresholdHr, FactKind.BPM, units)
    }

    SectionHeader(stringResource(Res.string.coach_training_load))
    FitCard {
        val all = listOf(s.load.fitness, s.load.fatigue, s.load.form) + s.load.weekly
        if (all.all { it.provenance == Provenance.MISSING } && all.map { it.note }.distinct().size == 1) {
            // One reason for all of it: said once.
            Fact(stringResource(Res.string.coach_load_all), s.load.fitness, FactKind.DECIMAL, units)
        } else {
            Fact(stringResource(Res.string.coach_fitness), s.load.fitness, FactKind.DECIMAL, units)
            Fact(stringResource(Res.string.coach_fatigue), s.load.fatigue, FactKind.DECIMAL, units)
            Fact(stringResource(Res.string.coach_form), s.load.form, FactKind.DECIMAL, units)
            s.load.weekly.asReversed().forEachIndexed { back, fact ->
                val label = when (back) {
                    0 -> stringResource(Res.string.coach_load_this_week)
                    1 -> stringResource(Res.string.coach_load_last_week)
                    else -> pluralStringResource(Res.plurals.coach_load_weeks_ago, back, back)
                }
                Fact(label, fact, FactKind.LOAD, units)
            }
        }
        Note(stringResource(Res.string.coach_load_note))
    }

    if (s.records.isNotEmpty() || s.results.isNotEmpty()) {
        SectionHeader(stringResource(Res.string.coach_records_races))
        FitCard {
            s.records.forEach { r ->
                val name = ActivityFormat.fastest(r.type).resolve()
                Fact(stringResource(Res.string.coach_result_line, name, TrainingFormat.date(r.achievedOn, s.asOf.year).resolve()), r.seconds, FactKind.SECONDS, units)
            }
            s.results.forEach { r ->
                val distance = CoachFormat.value(r.distanceMeters, FactKind.METERS, units)?.resolve() ?: stringResource(Res.string.coach_race)
                Fact(stringResource(Res.string.coach_result_line, distance, TrainingFormat.date(r.on, s.asOf.year).resolve()), r.seconds, FactKind.SECONDS, units)
            }
        }
    }

    SectionHeader(stringResource(Res.string.coach_planned_workouts))
    FitCard {
        val c = s.compliance
        if (c.planned == 0) {
            Text(stringResource(Res.string.coach_none_planned), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(Res.string.coach_compliance, c.completed, c.planned, c.skipped, c.missed), style = MaterialTheme.typography.bodyMedium)
            Fact(stringResource(Res.string.coach_done), c.completedShare, FactKind.SHARE, units)
        }
    }

    SectionHeader(stringResource(Res.string.coach_you))
    FitCard {
        Fact(stringResource(Res.string.coach_age), s.body.ageYears, FactKind.YEARS, units)
        Fact(stringResource(Res.string.coach_weight), s.body.weightKg, FactKind.KG, units)
        Fact(stringResource(Res.string.coach_height), s.body.heightCm, FactKind.CM, units)
        CoachFormat.sex(s.body.sex)?.let { Fact(stringResource(Res.string.coach_sex), SnapshotFact(provenance = Provenance.USER_ENTERED), FactKind.COUNT, units, valueText = it.resolve()) }
    }

    // Each card marks its own; here they are together, one reason at a time.
    val missing = CoachFormat.missingByReason(s)
    if (missing.isNotEmpty()) {
        SectionHeader(stringResource(Res.string.coach_all_not_known, s.missing.size))
        FitCard {
            missing.forEachIndexed { i, (reason, names) ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp))
                Text(names.map { it.resolve() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The weekly review: until the coach is connected, that it isn't; then the newest proposal, with what it would change,
 * what it is based on and what it doesn't know, and a button to ask for a review now.
 */
@Composable
private fun ColumnScope.Review(s: CoachState, onReview: () -> Unit, onApply: (String) -> Unit, onDismiss: (String) -> Unit) {
    val connected = s.modelConnected ?: return
    SectionHeader(stringResource(Res.string.coach_weekly_review))
    FitCard(Modifier.testTag(TestTags.COACH_REVIEW_CARD)) {
        if (!connected) {
            Text(stringResource(Res.string.coach_not_connected_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.coach_not_connected_text),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
            return@FitCard
        }
        val p = s.latest
        if (p == null) {
            Text(
                stringResource(Res.string.coach_no_review),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Proposal(p, s.snapshot, s.units, acting = s.acting == p.id, onApply = { onApply(p.id) }, onDismiss = { onDismiss(p.id) })
        }
        s.reviewError?.let { MessageBanner(it, isError = true, modifier = Modifier.padding(top = 10.dp)) }
        FitSecondaryButton(
            text = stringResource(if (s.reviewing) Res.string.coach_reviewing else Res.string.coach_review_my_week),
            onClick = onReview,
            enabled = !s.reviewing && s.acting == null,
            modifier = Modifier.padding(top = 12.dp).fillMaxWidth().testTag(TestTags.COACH_REVIEW),
        )
    }
}

@Composable
private fun Proposal(
    p: CoachProposalDto,
    snapshot: AthleteSnapshotDto?,
    units: UnitSystem,
    acting: Boolean,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val year = p.basedOn.year
    Note(CoachFormat.status(p, year).resolve())
    Text(p.summary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    if (p.changes.isNotEmpty()) {
        Text(stringResource(Res.string.coach_it_proposes), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
        p.changes.forEach { c ->
            val line = CoachFormat.change(c, year).resolve()
            // Its own text, not merged children's: VoiceOver reads nothing for those.
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { contentDescription = "$line. ${c.change.reason}" }) {
                Text(line, style = MaterialTheme.typography.bodyMedium)
                Note(c.change.reason)
            }
        }
    }
    if (p.citations.isNotEmpty()) {
        Text(stringResource(Res.string.coach_based_on), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
        p.citations.forEach { cited ->
            val name = snapshot?.let { CoachFormat.name(cited.path, it).resolve() } ?: cited.path
            Fact(name, cited.fact, CoachFormat.kind(cited.path), units)
        }
    }
    if (p.unknowns.isNotEmpty()) {
        Text(stringResource(Res.string.coach_not_known), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
        p.unknowns.forEach { u ->
            val name = snapshot?.let { CoachFormat.name(u.path, it).resolve() } ?: u.path
            val description = stringResource(Res.string.coach_unknown_description, name, u.reason)
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { contentDescription = description }) {
                Text(name, style = MaterialTheme.typography.bodyMedium)
                Note(u.reason)
            }
        }
    }
    Text(
        stringResource(Res.string.coach_written_by, p.model, p.promptVersion),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 14.dp),
    )
    if (p.status == ProposalStatus.PENDING) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            FitPrimaryButton(
                text = stringResource(Res.string.coach_apply),
                onClick = onApply,
                enabled = !acting,
                loading = acting,
                modifier = Modifier.weight(1f).testTag(TestTags.COACH_APPLY),
            )
            FitSecondaryButton(text = stringResource(Res.string.action_dismiss), onClick = onDismiss, enabled = !acting, modifier = Modifier.weight(1f).testTag(TestTags.COACH_DISMISS))
        }
    }
}

/** A number, where it came from, and any note; a missing one says why. */
@Composable
private fun Fact(label: String, fact: SnapshotFact, kind: FactKind, units: UnitSystem, valueText: String? = null) {
    val value = valueText ?: CoachFormat.value(fact, kind, units)?.resolve()
    val source = CoachFormat.source(fact.provenance).resolve()
    val notKnown = stringResource(Res.string.coach_value_not_known)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {
            contentDescription = listOfNotNull(label, value ?: notKnown, source, fact.note).joinToString(", ")
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(value ?: "—", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 8.dp))
            SourcePill(fact.provenance)
        }
        fact.note?.let { Note(it) }
    }
}

@Composable
private fun SourcePill(p: Provenance) {
    val missing = p == Provenance.MISSING
    Surface(
        shape = MaterialTheme.shapes.small,
        color = when (p) {
            Provenance.MEASURED -> MaterialTheme.colorScheme.primaryContainer
            Provenance.CALCULATED -> MaterialTheme.colorScheme.secondaryContainer
            Provenance.USER_ENTERED -> MaterialTheme.colorScheme.surfaceVariant
            Provenance.MISSING -> MaterialTheme.colorScheme.surface
        },
        border = if (missing) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        modifier = Modifier.clearAndSetSemantics { },
    ) {
        Text(CoachFormat.source(p).resolve(), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
}
