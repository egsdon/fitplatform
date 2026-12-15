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
import io.fitplatform.shared.ui.TabPage
import io.fitplatform.shared.ui.TestTags
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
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

    TabPage(title = "Coach", subtitle = "What your coach knows") {
        val snapshot = s.snapshot
        s.error?.let { MessageBanner(it, isError = true) }
        Review(s, onReview = vm::review, onApply = vm::apply, onDismiss = vm::dismiss)
        when {
            snapshot != null -> Snapshot(snapshot, s.units)
            s.loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> EmptyState(
                icon = FitIcons.Coach,
                title = "Couldn't load it",
                message = "What your coach knows comes from the server, so it needs a connection.",
                action = { FitPrimaryButton(text = "Try again", onClick = vm::refresh) },
            )
        }
    }
}

@Composable
private fun ColumnScope.Snapshot(s: AthleteSnapshotDto, units: UnitSystem) {
    SectionHeader("What it knows")
    FitCard(Modifier.testTag(TestTags.COACH_SNAPSHOT)) {
        Text("Everything it's told about you", style = MaterialTheme.typography.titleMedium)
        Text(
            "The coach must not use a number that isn't here. Each number says where it came from:",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Provenance.entries.forEach { p ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clearAndSetSemantics { contentDescription = "${CoachFormat.source(p)}: ${CoachFormat.sourceMeaning(p)}" },
                ) {
                    SourcePill(p)
                    Text(CoachFormat.sourceMeaning(p), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    SectionHeader("Running, last ${s.running.weeks.size} weeks")
    FitCard {
        s.running.weeks.asReversed().forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(TrainingFormat.range(w.startsOn, w.startsOn.plus(DatePeriod(days = 6))), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.4f))
                Text(CoachFormat.weekLine(w, units), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
            }
            listOfNotNull(w.seconds.note, w.meters.note).distinct().forEach { Note(it) }
        }
        Note("Time and distance as your watch recorded them; pace worked out from them.")
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        Fact("Weeks with running", s.running.weeksWithRunning, FactKind.COUNT, units)
        Fact("Runs a week", s.running.runsPerWeek, FactKind.DECIMAL, units)
        Fact("Longest run in 4 weeks (time)", s.running.longestRunSeconds, FactKind.SECONDS, units)
        Fact("Longest run in 4 weeks (distance)", s.running.longestRunMeters, FactKind.METERS, units)
        Fact("Zone 2 pace (last 4 weeks)", s.running.zone2PaceSecondsPerKm, FactKind.PACE, units)
        Fact("Zone 2 pace (4 weeks before)", s.running.zone2PacePreviousSecondsPerKm, FactKind.PACE, units)
        Fact("VO2max estimate", s.running.vo2maxEstimate, FactKind.DECIMAL, units)
        Fact("Threshold pace", s.running.thresholdPaceSecondsPerKm, FactKind.PACE, units)
        Fact("VO2max from a watch", s.running.vo2maxDevice, FactKind.DECIMAL, units)
    }

    SectionHeader("Heart rate")
    FitCard {
        Fact("Max heart rate", s.heart.maxHr, FactKind.BPM, units)
        Fact("Resting heart rate", s.heart.restingHr, FactKind.BPM, units)
        if (s.heart.zones.isNotEmpty()) {
            Text("Zones", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                s.heart.zones.forEach { z ->
                    Text("${z.zone}: ${z.minBpm}–${z.maxBpm}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Note("Shares of your max heart rate: 50–60 % up to 90–100 %.")
        }
        Fact("Lactate threshold heart rate", s.heart.lactateThresholdHr, FactKind.BPM, units)
    }

    SectionHeader("Training load")
    FitCard {
        val all = listOf(s.load.fitness, s.load.fatigue, s.load.form) + s.load.weekly
        if (all.all { it.provenance == Provenance.MISSING } && all.map { it.note }.distinct().size == 1) {
            // One reason for all of it: said once.
            Fact("Fitness, fatigue, form and weekly load", s.load.fitness, FactKind.DECIMAL, units)
        } else {
            Fact("Fitness (42-day average)", s.load.fitness, FactKind.DECIMAL, units)
            Fact("Fatigue (7-day average)", s.load.fatigue, FactKind.DECIMAL, units)
            Fact("Form (fitness − fatigue)", s.load.form, FactKind.DECIMAL, units)
            s.load.weekly.asReversed().forEachIndexed { back, fact ->
                Fact(if (back == 0) "This week" else if (back == 1) "Last week" else "$back weeks ago", fact, FactKind.LOAD, units)
            }
        }
        Note("From every sport: each activity's Edwards load, from heart rate.")
    }

    if (s.records.isNotEmpty() || s.results.isNotEmpty()) {
        SectionHeader("Records and races")
        FitCard {
            s.records.forEach { r ->
                Fact("Fastest ${ActivityFormat.effortLabel(r.type).lowercase()}, ${TrainingFormat.date(r.achievedOn, s.asOf.year)}", r.seconds, FactKind.SECONDS, units)
            }
            s.results.forEach { r ->
                val distance = CoachFormat.value(r.distanceMeters, FactKind.METERS, units) ?: "Race"
                Fact("$distance, ${TrainingFormat.date(r.on, s.asOf.year)}", r.seconds, FactKind.SECONDS, units)
            }
        }
    }

    SectionHeader("Planned workouts, last 4 weeks")
    FitCard {
        val c = s.compliance
        if (c.planned == 0) {
            Text("None planned, so there's nothing to say about how they went.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text("${c.completed} of ${c.planned} done · ${c.skipped} skipped · ${c.missed} missed", style = MaterialTheme.typography.bodyMedium)
            Fact("Done", c.completedShare, FactKind.SHARE, units)
        }
    }

    SectionHeader("You")
    FitCard {
        Fact("Age", s.body.ageYears, FactKind.YEARS, units)
        Fact("Weight", s.body.weightKg, FactKind.KG, units)
        Fact("Height", s.body.heightCm, FactKind.CM, units)
        CoachFormat.sex(s.body.sex)?.let { Fact("Sex", SnapshotFact(provenance = Provenance.USER_ENTERED), FactKind.COUNT, units, valueText = it) }
    }

    // Each card marks its own; here they are together, one reason at a time.
    val missing = CoachFormat.missingByReason(s)
    if (missing.isNotEmpty()) {
        SectionHeader("All that's not known (${s.missing.size})")
        FitCard {
            missing.forEachIndexed { i, (reason, names) ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp))
                Text(names.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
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
    SectionHeader("Weekly review")
    FitCard(Modifier.testTag(TestTags.COACH_REVIEW_CARD)) {
        if (!connected) {
            Text("The AI coach isn't connected yet", style = MaterialTheme.typography.titleMedium)
            Text(
                "Once it is, it reviews your week here and may propose changes for the coming days, which you apply or " +
                    "dismiss. Below is everything it will be told about you.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
            return@FitCard
        }
        val p = s.latest
        if (p == null) {
            Text(
                "No review yet. The coach reads what's below and your calendar, and may propose changes for the coming " +
                    "days. Nothing changes until you apply them.",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Proposal(p, s.snapshot, s.units, acting = s.acting == p.id, onApply = { onApply(p.id) }, onDismiss = { onDismiss(p.id) })
        }
        s.reviewError?.let { MessageBanner(it, isError = true, modifier = Modifier.padding(top = 10.dp)) }
        FitSecondaryButton(
            text = if (s.reviewing) "Reviewing…" else "Review my week",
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
    Note(CoachFormat.status(p, year))
    Text(p.summary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    if (p.changes.isNotEmpty()) {
        Text("It proposes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
        p.changes.forEach { c ->
            val line = CoachFormat.change(c, year)
            // Its own text, not merged children's: VoiceOver reads nothing for those.
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { contentDescription = "$line. ${c.change.reason}" }) {
                Text(line, style = MaterialTheme.typography.bodyMedium)
                Note(c.change.reason)
            }
        }
    }
    if (p.citations.isNotEmpty()) {
        Text("Based on", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
        p.citations.forEach { cited ->
            val name = snapshot?.let { CoachFormat.name(cited.path, it) } ?: cited.path
            Fact(name, cited.fact, CoachFormat.kind(cited.path), units)
        }
    }
    if (p.unknowns.isNotEmpty()) {
        Text("Not known", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
        p.unknowns.forEach { u ->
            val name = snapshot?.let { CoachFormat.name(u.path, it) } ?: u.path
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { contentDescription = "$name: not known. ${u.reason}" }) {
                Text(name, style = MaterialTheme.typography.bodyMedium)
                Note(u.reason)
            }
        }
    }
    Text(
        "Written by ${p.model}, instructions ${p.promptVersion}.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 14.dp),
    )
    if (p.status == ProposalStatus.PENDING) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            FitPrimaryButton(
                text = "Apply changes",
                onClick = onApply,
                enabled = !acting,
                loading = acting,
                modifier = Modifier.weight(1f).testTag(TestTags.COACH_APPLY),
            )
            FitSecondaryButton(text = "Dismiss", onClick = onDismiss, enabled = !acting, modifier = Modifier.weight(1f).testTag(TestTags.COACH_DISMISS))
        }
    }
}

/** A number, where it came from, and any note; a missing one says why. */
@Composable
private fun Fact(label: String, fact: SnapshotFact, kind: FactKind, units: UnitSystem, valueText: String? = null) {
    val value = valueText ?: CoachFormat.value(fact, kind, units)
    val source = CoachFormat.source(fact.provenance)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {
            contentDescription = listOfNotNull(label, value ?: "not known", source, fact.note).joinToString(", ")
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
        Text(CoachFormat.source(p), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
}
