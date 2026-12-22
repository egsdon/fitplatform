package io.fitplatform.shared.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.fitplatform.contracts.api.activity.Sport
import io.fitplatform.contracts.api.coach.HeartRateZoneDto
import io.fitplatform.contracts.api.plan.ScheduledWorkoutStatus
import io.fitplatform.contracts.api.profile.UnitSystem
import io.fitplatform.contracts.units.Units
import io.fitplatform.contracts.workout.EstimateContext
import io.fitplatform.contracts.workout.StepDuration
import io.fitplatform.contracts.workout.StepIntent
import io.fitplatform.contracts.workout.StepTarget
import io.fitplatform.contracts.workout.WorkoutDefinition
import io.fitplatform.contracts.workout.WorkoutEstimate
import io.fitplatform.contracts.workout.WorkoutEstimator
import io.fitplatform.contracts.workout.WorkoutStep
import io.fitplatform.contracts.workout.WorkoutText
import io.fitplatform.contracts.workout.WorkoutValidation
import io.fitplatform.domain.AppError
import io.fitplatform.domain.Outcome
import io.fitplatform.domain.PlannedWorkout
import io.fitplatform.domain.ProfileRepository
import io.fitplatform.domain.ServerClock
import io.fitplatform.domain.TrainingRepository
import io.fitplatform.domain.userMessage
import io.fitplatform.shared.UiText
import io.fitplatform.shared.resources.Res
import io.fitplatform.shared.resources.editor_check_values
import io.fitplatform.shared.resources.editor_conflict
import io.fitplatform.shared.resources.editor_deleted
import io.fitplatform.shared.resources.editor_enter_both_ends
import io.fitplatform.shared.resources.editor_enter_count
import io.fitplatform.shared.resources.editor_enter_distance
import io.fitplatform.shared.resources.editor_enter_pace
import io.fitplatform.shared.resources.editor_enter_reps
import io.fitplatform.shared.resources.editor_enter_time
import io.fitplatform.shared.resources.editor_enter_tolerance
import io.fitplatform.shared.resources.editor_heart_rate
import io.fitplatform.shared.resources.editor_hr_zone
import io.fitplatform.shared.resources.editor_intent_active
import io.fitplatform.shared.resources.editor_intent_cooldown
import io.fitplatform.shared.resources.editor_intent_other
import io.fitplatform.shared.resources.editor_intent_recovery
import io.fitplatform.shared.resources.editor_intent_rest
import io.fitplatform.shared.resources.editor_intent_warmup
import io.fitplatform.shared.resources.editor_lap_button
import io.fitplatform.shared.resources.editor_not_editable_done
import io.fitplatform.shared.resources.editor_not_editable_skipped
import io.fitplatform.shared.resources.editor_pace
import io.fitplatform.shared.resources.editor_reps
import io.fitplatform.shared.resources.editor_target_none
import io.fitplatform.shared.resources.workout_metric_distance
import io.fitplatform.shared.resources.workout_metric_time
import io.fitplatform.shared.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import org.jetbrains.compose.resources.StringResource

/** How a step in the editor ends. */
enum class DurationKind(val label: StringResource) {
    TIME(Res.string.workout_metric_time),
    DISTANCE(Res.string.workout_metric_distance),
    LAP_BUTTON(Res.string.editor_lap_button),
    REPS(Res.string.editor_reps),
}

/** What a step in the editor aims for. */
enum class TargetKind(val label: StringResource) {
    OPEN(Res.string.editor_target_none),
    PACE(Res.string.editor_pace),
    HR_ZONE(Res.string.editor_hr_zone),
    HEART_RATE(Res.string.editor_heart_rate),
}

/**
 * One step as typed. Values stay text until saving, so a half-typed value is never lost or rewritten. A step read
 * from a saved workout remembers its [source] and how it was first [shown]: a field left as shown keeps the source's
 * exact value, so a distance shown in miles is not nudged by rounding when the workout is saved.
 */
data class StepDraft(
    val key: Int,
    val intent: StepIntent = StepIntent.ACTIVE,
    val durationKind: DurationKind = DurationKind.TIME,
    /** "10:00" for a time, "1.5" (km or mi) for a distance, "12" for reps. */
    val duration: String = "",
    val targetKind: TargetKind = TargetKind.OPEN,
    /** "4:30", per km or mi. */
    val pace: String = "",
    /** Seconds either side of the pace, per km or mi. */
    val tolerance: String = "",
    val zone: Int = 2,
    val hrLow: String = "",
    val hrHigh: String = "",
    val notes: String = "",
    val source: WorkoutStep.Single? = null,
    val shown: StepDraft? = null,
) {
    internal val durationAsShown: Boolean
        get() = shown != null && durationKind == shown.durationKind && duration == shown.duration

    internal val targetAsShown: Boolean
        get() = shown != null && targetKind == shown.targetKind && pace == shown.pace && tolerance == shown.tolerance &&
            zone == shown.zone && hrLow == shown.hrLow && hrHigh == shown.hrHigh
}

/** A top-level entry of the workout: a step, a repeated block of steps, or one the editor keeps as it is. */
sealed interface BlockDraft {
    val key: Int

    data class Step(override val key: Int, val step: StepDraft) : BlockDraft

    data class Repeat(override val key: Int, val count: String, val steps: List<StepDraft>) : BlockDraft

    /**
     * A step or repeat this editor cannot change (a power target, an HR-based end, repeats inside repeats): saved
     * exactly as it is. It can still be moved or removed.
     */
    data class Kept(override val key: Int, val step: WorkoutStep) : BlockDraft
}

data class WorkoutForm(
    val name: String = "",
    val sport: Sport = Sport.RUNNING,
    val description: String = "",
    val date: LocalDate,
    val blocks: List<BlockDraft>,
)

/** A workout built from the form, or the errors keyed by the server's field paths (`steps[1].duration.seconds`). */
data class BuiltWorkout(val definition: WorkoutDefinition?, val errors: Map<String, UiText>)

/** Between the workout format and the editor's form. */
object WorkoutDrafts {
    /** The sports offered for a workout of your own. */
    val SPORTS = listOf(Sport.RUNNING, Sport.CYCLING, Sport.SWIMMING, Sport.WALKING, Sport.HIKING, Sport.STRENGTH, Sport.OTHER)

    private val PACED = setOf(Sport.RUNNING, Sport.WALKING, Sport.HIKING, Sport.CYCLING, Sport.SWIMMING, Sport.OTHER)

    fun intentLabel(intent: StepIntent): StringResource = when (intent) {
        StepIntent.WARMUP -> Res.string.editor_intent_warmup
        StepIntent.ACTIVE -> Res.string.editor_intent_active
        StepIntent.RECOVERY -> Res.string.editor_intent_recovery
        StepIntent.REST -> Res.string.editor_intent_rest
        StepIntent.COOLDOWN -> Res.string.editor_intent_cooldown
        StepIntent.OTHER -> Res.string.editor_intent_other
    }

    /** The ends a step of [sport] can have, plus [current] even if it does not fit (the check then says why). */
    fun durationKinds(sport: Sport, current: DurationKind): List<DurationKind> = DurationKind.entries.filter {
        it == current || when (it) {
            DurationKind.DISTANCE -> sport != Sport.STRENGTH
            DurationKind.REPS -> sport == Sport.STRENGTH
            else -> true
        }
    }

    fun targetKinds(sport: Sport, current: TargetKind): List<TargetKind> =
        TargetKind.entries.filter { it == current || it != TargetKind.PACE || sport in PACED }

    fun blocks(definition: WorkoutDefinition, units: UnitSystem, nextKey: () -> Int): List<BlockDraft> = definition.steps.map { step ->
        when (step) {
            is WorkoutStep.Single -> stepDraft(step, units, nextKey())?.let { BlockDraft.Step(it.key, it) } ?: BlockDraft.Kept(nextKey(), step)
            is WorkoutStep.Repeat -> {
                val inner = step.steps.map { (it as? WorkoutStep.Single)?.let { s -> stepDraft(s, units, nextKey()) } }
                if (inner.all { it != null }) {
                    BlockDraft.Repeat(nextKey(), step.count.toString(), inner.filterNotNull())
                } else {
                    BlockDraft.Kept(nextKey(), step)
                }
            }
        }
    }

    /** Null for a step the editor cannot show field by field. */
    fun stepDraft(step: WorkoutStep.Single, units: UnitSystem, key: Int): StepDraft? {
        val (kind, text) = when (val d = step.duration) {
            is StepDuration.Time -> DurationKind.TIME to TrainingFormat.clock(d.seconds)
            is StepDuration.Distance -> DurationKind.DISTANCE to distanceText(d.meters, units)
            StepDuration.LapButton -> DurationKind.LAP_BUTTON to ""
            is StepDuration.Reps -> DurationKind.REPS to d.count.toString()
            is StepDuration.HeartRateAbove, is StepDuration.HeartRateBelow -> return null
        }
        val base = StepDraft(key = key, intent = step.intent, durationKind = kind, duration = text, notes = step.notes.orEmpty(), source = step)
        val draft = withTarget(base, step.target, units) ?: return null
        return draft.copy(shown = draft)
    }

    /** [step] aiming for [t]; null for a target the form has no fields for. */
    fun withTarget(step: StepDraft, t: StepTarget, units: UnitSystem): StepDraft? = when (t) {
        StepTarget.Open -> step.copy(targetKind = TargetKind.OPEN)
        is StepTarget.Pace -> step.copy(
            targetKind = TargetKind.PACE,
            pace = paceText(t.secondsPerKm, units),
            tolerance = if (t.toleranceSeconds == 0) "" else perUnit(t.toleranceSeconds.toDouble(), units).roundToInt().toString(),
        )
        is StepTarget.HeartRateZone -> step.copy(targetKind = TargetKind.HR_ZONE, zone = t.zone)
        is StepTarget.HeartRate -> step.copy(targetKind = TargetKind.HEART_RATE, hrLow = t.minBpm.toString(), hrHigh = t.maxBpm.toString())
        is StepTarget.Speed, is StepTarget.Cadence, is StepTarget.Power -> null
    }

    /** How long [step] is, as it stands in the form; null when that can't be read. */
    fun duration(step: StepDraft, units: UnitSystem): StepDuration? {
        val errors = mutableMapOf<String, UiText>()
        return single(step, "", units, errors).duration.takeIf { errors.keys.none { it.startsWith(".duration") } }
    }

    /** What [step] aims for, as it stands in the form; null when that can't be read. */
    fun target(step: StepDraft, units: UnitSystem): StepTarget? {
        val errors = mutableMapOf<String, UiText>()
        return single(step, "", units, errors).target.takeIf { errors.keys.none { it.startsWith(".target") } }
    }

    /** The workout the form describes, checked with the same rules as the server. */
    fun build(form: WorkoutForm, units: UnitSystem): BuiltWorkout {
        val errors = linkedMapOf<String, UiText>()
        val definition = read(form, units, errors)
        // Values that could not be read are reported as such; the rules then apply to the rest, not to the stand-ins
        // put in their place (a pace that could not be read would also make its tolerance look too large).
        val unread = errors.keys.map(::area).toSet()
        WorkoutValidation.validate(definition).forEach { e -> if (area(e.field) !in unread && e.field !in errors) errors[e.field] = UiText.Plain(e.message) }
        return BuiltWorkout(definition.takeIf { errors.isEmpty() }, errors)
    }

    /** The form as a workout whatever state it is in, to draw it while it is being written. */
    fun sketch(form: WorkoutForm, units: UnitSystem): WorkoutDefinition = read(form, units, mutableMapOf())

    private fun read(form: WorkoutForm, units: UnitSystem, errors: MutableMap<String, UiText>): WorkoutDefinition {
        val steps = form.blocks.mapIndexed { i, block ->
            val at = "steps[$i]"
            when (block) {
                is BlockDraft.Step -> single(block.step, at, units, errors)
                is BlockDraft.Repeat -> {
                    val count = block.count.trim().toIntOrNull()
                    if (count == null) errors["$at.count"] = uiText(Res.string.editor_enter_count)
                    WorkoutStep.Repeat(count ?: 0, block.steps.mapIndexed { j, s -> single(s, "$at.steps[$j]", units, errors) })
                }
                is BlockDraft.Kept -> block.step
            }
        }
        return WorkoutDefinition(
            sport = form.sport,
            name = form.name.trim(),
            description = form.description.trim().ifEmpty { null },
            steps = steps,
        )
    }

    /** The part of a step a field belongs to: `steps[0].target.secondsPerKm` is in `steps[0].target`. */
    private fun area(field: String): String {
        for (part in listOf(".target", ".duration")) {
            val i = field.indexOf(part)
            if (i >= 0) return field.substring(0, i + part.length)
        }
        return field
    }

    private fun single(s: StepDraft, at: String, units: UnitSystem, errors: MutableMap<String, UiText>): WorkoutStep.Single {
        val duration: StepDuration = when {
            s.durationAsShown && s.source != null -> s.source.duration
            s.durationKind == DurationKind.TIME -> TrainingFormat.parseTime(s.duration)?.let { StepDuration.Time(it) }
                ?: StepDuration.Time(0).also { errors["$at.duration.seconds"] = uiText(Res.string.editor_enter_time) }
            s.durationKind == DurationKind.DISTANCE -> parseDistance(s.duration, units)?.let { StepDuration.Distance(it) }
                ?: StepDuration.Distance(0).also { errors["$at.duration.meters"] = uiText(Res.string.editor_enter_distance) }
            s.durationKind == DurationKind.LAP_BUTTON -> StepDuration.LapButton
            else -> s.duration.trim().toIntOrNull()?.let { StepDuration.Reps(it) }
                ?: StepDuration.Reps(0).also { errors["$at.duration.count"] = uiText(Res.string.editor_enter_reps) }
        }
        val target: StepTarget = when {
            s.targetAsShown && s.source != null -> s.source.target
            s.targetKind == TargetKind.OPEN -> StepTarget.Open
            s.targetKind == TargetKind.PACE -> {
                val pace = TrainingFormat.parseTime(s.pace)?.let { perKm(it.toDouble(), units).roundToInt() }
                if (pace == null) errors["$at.target.secondsPerKm"] = uiText(Res.string.editor_enter_pace)
                val tolerance = if (s.tolerance.isBlank()) 0 else s.tolerance.trim().toIntOrNull()?.let { perKm(it.toDouble(), units).roundToInt() }
                if (tolerance == null) errors["$at.target.toleranceSeconds"] = uiText(Res.string.editor_enter_tolerance)
                StepTarget.Pace(pace ?: 0, tolerance ?: 0)
            }
            s.targetKind == TargetKind.HR_ZONE -> StepTarget.HeartRateZone(s.zone)
            else -> {
                val low = s.hrLow.trim().toIntOrNull()
                val high = s.hrHigh.trim().toIntOrNull()
                if (low == null || high == null) errors["$at.target"] = uiText(Res.string.editor_enter_both_ends)
                StepTarget.HeartRate(low ?: 0, high ?: 0)
            }
        }
        return WorkoutStep.Single(s.intent, duration, target, s.notes.trim().ifEmpty { null })
    }

    private fun meterPerUnit(units: UnitSystem) = if (units == UnitSystem.IMPERIAL) Units.METERS_PER_MILE else Units.METERS_PER_KM

    /** Seconds per km as seconds per the user's unit, and back. */
    private fun perUnit(secondsPerKm: Double, units: UnitSystem) = secondsPerKm * meterPerUnit(units) / Units.METERS_PER_KM

    private fun perKm(secondsPerUnit: Double, units: UnitSystem) = secondsPerUnit * Units.METERS_PER_KM / meterPerUnit(units)

    fun paceText(secondsPerKm: Int, units: UnitSystem): String = TrainingFormat.clock(perUnit(secondsPerKm.toDouble(), units).roundToInt())

    /** "1.5" km, "0.8" km, "3.11" mi: to the meter in km, to 0.01 mi. */
    fun distanceText(meters: Int, units: UnitSystem): String =
        decimal(meters / meterPerUnit(units), if (units == UnitSystem.IMPERIAL) 2 else 3)

    fun parseDistance(text: String, units: UnitSystem): Int? {
        val value = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (!(value > 0)) return null
        return (value * meterPerUnit(units)).roundToInt()
    }

    private fun decimal(value: Double, places: Int): String {
        val factor = 10.0.pow(places).toLong()
        val scaled = (value * factor).roundToLong()
        val fraction = (scaled % factor).toString().padStart(places, '0').trimEnd('0')
        return if (fraction.isEmpty()) "${scaled / factor}" else "${scaled / factor}.$fraction"
    }
}

data class WorkoutEditorState(
    val today: LocalDate,
    val isNew: Boolean,
    /** Null while an existing workout loads. */
    val form: WorkoutForm? = null,
    val units: UnitSystem = UnitSystem.METRIC,
    val busy: Boolean = false,
    /** By the server's field paths: `name`, `scheduledOn`, `steps[1].duration.seconds`. */
    val errors: Map<String, UiText> = emptyMap(),
    /** The workout as one line, when the form makes a valid one. */
    val preview: String? = null,
    /** Its time and distance worked out from the steps, as far as the athlete's paces are known. */
    val estimate: WorkoutEstimate? = null,
    /** The paces predicted for the athlete, by race distance in meters, in seconds per km. Empty while unknown. */
    val race: Map<Int, Int> = emptyMap(),
    /** Your heart rate zones; empty when they aren't known. */
    val zones: List<HeartRateZoneDto> = emptyList(),
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    /** Why this workout can't be changed here, when it can't. */
    val notEditable: UiText? = null,
    /** Set once saved: the workout to show. */
    val savedId: String? = null,
)

/**
 * A new workout of your own, or a planned one's name, sport and steps. The day of a new one is chosen here; an
 * existing one moves from its own page. The same rules as the server are checked before sending, and, once a save
 * has been tried, again on every change.
 *
 * A new one begins as its [start]'s steps, at the athlete's own [paces] once those are known.
 */
@OptIn(ExperimentalUuidApi::class)
class WorkoutEditorViewModel(
    private val id: String?,
    date: LocalDate?,
    private val training: TrainingRepository,
    profiles: ProfileRepository,
    clock: Clock = ServerClock,
    private val requestKey: String = Uuid.random().toString(),
    private val start: WorkoutStart = WorkoutStart.BLANK,
    paces: KnownPaces? = null,
) : ViewModel() {
    private var nextKey = 0

    private val _state = MutableStateFlow(
        clock.todayIn(TimeZone.currentSystemDefault()).let { today ->
            WorkoutEditorState(
                today = today,
                isNew = id == null,
                form = if (id == null) WorkoutForm(sport = start.sport, date = maxOf(date ?: today, today), blocks = startBlocks(emptyMap(), UnitSystem.METRIC)) else null,
            )
        },
    )
    val state: StateFlow<WorkoutEditorState> = _state.asStateFlow()

    private var version: Long? = null

    /** The workout as last read, to show again in other units. */
    private var loaded: PlannedWorkout? = null
    private var touched = false

    /** Whether a save has been tried: from then on, errors follow every change. */
    private var checked = false

    /** Whether the name is the user's: until then it follows the steps. */
    private var named = id != null
    private var context = EstimateContext()

    init {
        if (paces != null) {
            viewModelScope.launch {
                val race = paces.race()
                _state.update { it.copy(race = race) }
                restart()
                refreshPreview()
            }
            viewModelScope.launch {
                val zones = paces.zones()
                _state.update { it.copy(zones = zones) }
            }
            viewModelScope.launch {
                context = paces.estimate(_state.value.today)
                refreshPreview()
            }
        }
        viewModelScope.launch {
            profiles.observe().collect { p ->
                if (p == null) return@collect
                val zone = runCatching { TimeZone.of(p.timezone) }.getOrNull()
                val unitsChanged = p.unitSystem != _state.value.units
                _state.update { s ->
                    val today = zone?.let { clock.todayIn(it) } ?: s.today
                    // A new workout is for today or later in the profile's timezone.
                    val form = if (s.isNew && s.form != null) s.form.copy(date = maxOf(s.form.date, today)) else s.form
                    s.copy(today = today, units = p.unitSystem, form = form)
                }
                // Read before the profile came: show it again in the profile's units, unless already changed.
                if (unitsChanged && !touched) loaded?.let(::fill) ?: restart()
                refreshPreview()
            }
        }
        if (id != null) {
            viewModelScope.launch {
                training.cachedWorkout(id)?.let(::fill)
                when (val r = training.workout(id)) {
                    is Outcome.Success -> if (!touched) fill(r.value) else version = r.value.version
                    is Outcome.Failure -> when {
                        r.error == AppError.NotFound -> _state.update { it.copy(notEditable = DELETED) }
                        _state.value.form == null -> _state.update { it.copy(message = UiText.Plain(r.error.userMessage()), messageIsError = true) }
                    }
                }
            }
        }
    }

    private fun startBlocks(race: Map<Int, Int>, units: UnitSystem): List<BlockDraft> =
        WorkoutDrafts.blocks(WorkoutDefinition(sport = start.sport, name = "", steps = start.steps(race)), units) { nextKey++ }

    /** A new workout's first steps again, now that more is known, unless they have been changed. */
    private fun restart() {
        if (id != null || touched) return
        _state.update { s -> s.copy(form = s.form?.copy(blocks = startBlocks(s.race, s.units))) }
    }

    private fun fill(w: PlannedWorkout) {
        version = w.version
        loaded = w
        if (w.status != ScheduledWorkoutStatus.PLANNED) {
            val why = if (w.status == ScheduledWorkoutStatus.COMPLETED) Res.string.editor_not_editable_done else Res.string.editor_not_editable_skipped
            _state.update { it.copy(notEditable = uiText(why)) }
            return
        }
        val units = _state.value.units
        _state.update {
            it.copy(
                notEditable = null,
                form = WorkoutForm(
                    name = w.definition.name,
                    sport = w.definition.sport,
                    description = w.definition.description.orEmpty(),
                    date = w.scheduledOn,
                    blocks = WorkoutDrafts.blocks(w.definition, units) { nextKey++ },
                ),
            )
        }
        refreshPreview()
    }

    fun update(change: (WorkoutForm) -> WorkoutForm) = edit { change(it) }

    /** A name that says what the steps are, for a workout that hasn't been given one. */
    fun suggestName(name: String) {
        if (named || _state.value.form?.name == name) return
        _state.update { s -> s.copy(form = s.form?.copy(name = name)) }
        refreshPreview()
    }

    /** The user's own name for it; an empty one goes back to following the steps. */
    fun rename(name: String, description: String) {
        named = id != null || name.isNotBlank()
        edit { it.copy(name = name, description = description) }
    }

    fun updateStep(key: Int, change: (StepDraft) -> StepDraft) = edit { form ->
        form.copy(
            blocks = form.blocks.map { b ->
                when {
                    b is BlockDraft.Step && b.key == key -> b.copy(step = change(b.step))
                    b is BlockDraft.Repeat -> b.copy(steps = b.steps.map { if (it.key == key) change(it) else it })
                    else -> b
                }
            },
        )
    }

    fun setRepeatCount(key: Int, count: String) = edit { form ->
        form.copy(blocks = form.blocks.map { if (it is BlockDraft.Repeat && it.key == key) it.copy(count = count.filter(Char::isDigit).take(2)) else it })
    }

    /** A 10-minute active step after the last one, to change from there. */
    fun addStep() = edit { form ->
        val key = nextKey++
        form.copy(blocks = form.blocks + BlockDraft.Step(key, StepDraft(key, duration = "10:00")))
    }

    /** "Repeat 4 times: 3:00 active, 2:00 recovery", the usual interval shape, to change from there. */
    fun addRepeat() = edit { form ->
        val key = nextKey++
        val work = StepDraft(nextKey++, StepIntent.ACTIVE, duration = "3:00")
        val easy = StepDraft(nextKey++, StepIntent.RECOVERY, duration = "2:00")
        form.copy(blocks = form.blocks + BlockDraft.Repeat(key, "4", listOf(work, easy)))
    }

    fun addStepToRepeat(repeatKey: Int) = edit { form ->
        form.copy(
            blocks = form.blocks.map {
                if (it is BlockDraft.Repeat && it.key == repeatKey) it.copy(steps = it.steps + StepDraft(nextKey++, duration = "1:00")) else it
            },
        )
    }

    /** Removes a top-level entry, or a step inside a repeat. */
    fun remove(key: Int) = edit { form ->
        form.copy(
            blocks = form.blocks.filterNot { it.key == key }.map { b ->
                if (b is BlockDraft.Repeat) b.copy(steps = b.steps.filterNot { it.key == key }) else b
            },
        )
    }

    /** Moves an entry among the others, or a step among its repeat's. */
    fun move(key: Int, by: Int) = edit { form ->
        form.copy(
            blocks = form.blocks.moved(form.blocks.indexOfFirst { it.key == key }, by).map { b ->
                if (b is BlockDraft.Repeat) b.copy(steps = b.steps.moved(b.steps.indexOfFirst { it.key == key }, by)) else b
            },
        )
    }

    private fun <T> List<T>.moved(from: Int, by: Int): List<T> =
        if (from < 0 || from + by !in indices) this else toMutableList().apply { add(from + by, removeAt(from)) }

    /** The days that already hold something, for choosing the workout's. */
    suspend fun busyDays(from: LocalDate, to: LocalDate) = training.busyDays(from, to)

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun save() {
        val s = _state.value
        val form = s.form ?: return
        if (s.busy) return
        checked = true
        val built = WorkoutDrafts.build(form, s.units)
        val definition = built.definition
        if (definition == null) {
            _state.update { it.copy(errors = built.errors, message = CHECK_VALUES, messageIsError = true) }
            return
        }
        _state.update { it.copy(busy = true, errors = emptyMap(), message = null) }
        viewModelScope.launch {
            val result = if (id == null) {
                training.create(form.date, definition, requestKey)
            } else {
                training.edit(id, definition, version ?: 0)
            }
            when (result) {
                is Outcome.Success -> _state.update { it.copy(busy = false, savedId = result.value.id) }
                is Outcome.Failure -> failed(result.error)
            }
        }
    }

    /** The screen has moved on to the saved workout. */
    fun opened() = _state.update { it.copy(savedId = null) }

    private suspend fun failed(error: AppError) {
        when (error) {
            is AppError.Validation -> _state.update {
                it.copy(
                    busy = false,
                    // The server names fields of the workout as `definition.steps[0]...`; the form as `steps[0]...`.
                    errors = error.fieldErrors.entries.associate { (k, v) -> k.removePrefix("definition.") to UiText.Plain(v) },
                    message = error.message?.let(UiText::Plain) ?: CHECK_VALUES,
                    messageIsError = true,
                )
            }
            is AppError.Conflict -> {
                // Changed on another device: keep the user's edits, take the new version, and say what saving does now.
                if (id != null) (training.workout(id) as? Outcome.Success)?.value?.let { version = it.version }
                _state.update {
                    it.copy(
                        busy = false,
                        message = uiText(Res.string.editor_conflict),
                        messageIsError = true,
                    )
                }
            }
            AppError.NotFound -> _state.update { it.copy(busy = false, notEditable = DELETED) }
            else -> _state.update { it.copy(busy = false, message = UiText.Plain(error.userMessage()), messageIsError = true) }
        }
    }

    private fun edit(change: (WorkoutForm) -> WorkoutForm) {
        touched = true
        _state.update { s -> s.copy(form = s.form?.let(change)) }
        refreshPreview()
    }

    private fun refreshPreview() {
        _state.update { s ->
            val form = s.form ?: return@update s
            val built = WorkoutDrafts.build(form, s.units)
            s.copy(
                preview = built.definition?.let { WorkoutText.summary(it, s.units) },
                estimate = WorkoutEstimator.estimate(WorkoutDrafts.sketch(form, s.units), context),
                errors = if (checked) built.errors else s.errors,
            )
        }
    }

    private companion object {
        val CHECK_VALUES: UiText = uiText(Res.string.editor_check_values)
        val DELETED: UiText = uiText(Res.string.editor_deleted)
    }
}
