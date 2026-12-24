package io.fitplatform.backend.openapi

import io.fitplatform.backend.activity.ActivityService
import io.fitplatform.backend.sync.SyncController
import io.fitplatform.backend.training.CalendarService

/**
 * What the code cannot say about an operation: a summary, what parameters mean and their limits,
 * response headers. Keyed by operationId. [OpenApiGenerator] fails when an operation has no notes,
 * or when a note names an operation or parameter that does not exist, so these cannot go stale silently.
 * Error codes and conventions (idempotency, versions) are in docs/03-api-contracts.md.
 */
data class OperationNotes(
    val summary: String,
    val description: String? = null,
    val params: Map<String, ParamNote> = emptyMap(),
    val responseHeaders: Map<String, String> = emptyMap(),
    /** The media type of a `200` that is a file, not JSON. */
    val fileResponse: String? = null,
    /** Where a `302` leads, for an operation that sometimes answers with one instead of the file. */
    val redirect: String? = null,
)

data class ParamNote(
    val description: String,
    /** The handler requires it although Spring binds it as optional (to answer with a specific error code). */
    val required: Boolean = false,
    val format: String? = null,
    val minimum: Long? = null,
    val maximum: Long? = null,
    /** A default the handler applies (Spring's own `defaultValue` is read from the code). */
    val default: Long? = null,
)

private const val ETAG_FORMAT = "The profile's version, e.g. `\"3\"`."
private const val WORKOUT_ETAG = "The workout's version, e.g. `\"3\"`."
private val RESHAPE = ParamNote("Whether the app knows the suggestions that build the plan anew; without it they are left out.")

val operationNotes: Map<String, OperationNotes> = mapOf(
    "authRegister" to OperationNotes(
        summary = "Create an account",
        description = "Returns tokens, so the new account is signed in. `409 EMAIL_TAKEN` when the email already has " +
            "an account; `400 VALIDATION_FAILED` with `fieldErrors` for invalid fields. Where the server can send email, " +
            "`403 EMAIL_CODE_NEEDED` without `emailCode`: a code went to the address, so send the same again with it. " +
            "`403 REGISTRATION_CLOSED` where only listed emails and invite codes open an account.",
    ),
    "authForgotPassword" to OperationNotes(
        summary = "Ask for a code to set a new password",
        description = "Emails six digits, for 15 minutes, if the address has an account. The answer doesn't say whether it has. " +
            "`503 EMAIL_NOT_CONFIGURED` where the server can't send email.",
    ),
    "authResetPassword" to OperationNotes(
        summary = "Set a new password with the emailed code",
        description = "Returns tokens, so this device is signed in; every other sign-in ends. `400 VALIDATION_FAILED` on `code` " +
            "when it isn't right, was used, or is too old; five wrong ones end it.",
    ),
    "authLogin" to OperationNotes(
        summary = "Sign in",
        description = "`401 INVALID_CREDENTIALS` for an unknown email or a wrong password.",
    ),
    "authRefresh" to OperationNotes(
        summary = "Get new tokens with a refresh token",
        description = "A refresh token works once: the response carries a new one. Reusing an old one signs that " +
            "device out (`401 INVALID_REFRESH_TOKEN`), which protects against a stolen token.",
    ),
    "authLogout" to OperationNotes(
        summary = "Sign out this device",
        description = "Revokes this device's refresh token. Other devices stay signed in. With `pushToken`, this " +
            "phone also stops getting pushes, if the address is this account's.",
    ),
    "accountGet" to OperationNotes(
        summary = "Read your account",
        description = "The email you sign in with, your phone number if you gave one, and since when.",
    ),
    "accountUpdate" to OperationNotes(
        summary = "Change your phone number",
        description = "Kept as typed and only shown back to you; null or blank takes it away. `400 VALIDATION_FAILED` on `phone` if it can't be one.",
    ),
    "accountChangePassword" to OperationNotes(
        summary = "Change your password",
        description = "Asks for the current one: `403 INVALID_CREDENTIALS` if it isn't right. The other devices are " +
            "signed out; the one whose `refreshToken` is sent stays signed in. Not idempotent by `Idempotency-Key`, " +
            "so no fingerprint of a request with a password is stored.",
    ),
    "photoGet" to OperationNotes(
        summary = "Read your profile picture",
        description = "A JPEG. `404` without one; `304` when it is still the one in `If-None-Match`.",
        params = mapOf("If-None-Match" to ParamNote("The `ETag` of the picture you have.")),
        responseHeaders = mapOf("ETag" to "Changes with every new picture."),
        fileResponse = "image/jpeg",
    ),
    "photoSet" to OperationNotes(
        summary = "Set your profile picture",
        description = "Replaces the one before. `400 VALIDATION_FAILED` on `file` unless it is a JPEG of at most 1 MB and 2048 pixels a side.",
        params = mapOf("file" to ParamNote("The JPEG, already cropped.")),
    ),
    "photoRemove" to OperationNotes(
        summary = "Remove your profile picture",
        description = "Also fine without one.",
    ),
    "accountExport" to OperationNotes(
        summary = "Export your data",
        description = "A ZIP of everything stored about you: `account.json` (account, profile, records, " +
            "plans, workouts, the coach's proposals, every request to its model, and connections to other services " +
            "without their tokens), a README, and for each activity a JSON file with its detail and every recorded sample, plus the file you imported, as uploaded.",
        responseHeaders = mapOf("Content-Disposition" to "`attachment` with a file name for the ZIP."),
        fileResponse = "application/zip",
    ),
    "accountDelete" to OperationNotes(
        summary = "Delete your account",
        description = "Deletes the account and everything in it, files included; it can't be undone. Asks for the " +
            "password again: `403 INVALID_CREDENTIALS` if it isn't right. Sign-in tokens stop working for anything. " +
            "Not idempotent by `Idempotency-Key`, so no fingerprint of a request with a password is stored; repeating " +
            "it after success gets `404`.",
    ),
    "pushDeviceRegister" to OperationNotes(
        summary = "Receive pushes on this phone",
        description = "Registers the address Firebase (Android) or Apple (iOS) gave the app. The server sends it only " +
            "silent messages that make the app refresh, at most one per 20 minutes, after an activity arrives or is " +
            "deleted. Registering again keeps it current; an address registered by another account moves to this one. " +
            "Accepted but not kept while the server has no keys for that platform. `400 VALIDATION_FAILED` on `token` " +
            "if it isn't an address of that platform's form. Addresses not registered again for 60 days are dropped; " +
            "signing out with `pushToken` drops it at once.",
    ),
    "profileGet" to OperationNotes(
        summary = "Read your profile",
        responseHeaders = mapOf("ETag" to "$ETAG_FORMAT Send it back in `If-Match` when saving."),
    ),
    "profileUpdate" to OperationNotes(
        summary = "Save your profile",
        description = "Replaces the whole profile. `428 PRECONDITION_REQUIRED` without `If-Match`; " +
            "`412 VERSION_CONFLICT` when another device saved first (read the profile again, then retry).",
        params = mapOf(
            "If-Match" to ParamNote("The `ETag` of the version you edited: `\"3\"`, `W/\"3\"` or `3`.", required = true),
        ),
        responseHeaders = mapOf("ETag" to "The new version. $ETAG_FORMAT"),
    ),
    "activityImport" to OperationNotes(
        summary = "Import activity files",
        description = "A `.fit` or `.gpx` file, or a `.zip` of them, processed before the response. Each file gets its own " +
            "result; a file you already imported is reported as `DUPLICATE`, not stored twice.",
        params = mapOf("file" to ParamNote("The `.fit` or `.zip` file.")),
    ),
    "activityList" to OperationNotes(
        summary = "List your activities",
        description = "Newest first, in pages: pass a page's `nextCursor` to get the next one.",
        params = mapOf(
            "sport" to ParamNote("Only activities of this sport."),
            "from" to ParamNote(
                "Only activities that start at or after this ISO-8601 instant, e.g. `2026-12-01T00:00:00Z`.",
                format = "date-time",
            ),
            "to" to ParamNote("Only activities that start before this ISO-8601 instant.", format = "date-time"),
            "cursor" to ParamNote("The `nextCursor` of the previous page."),
            "limit" to ParamNote(
                "Activities per page.",
                minimum = 1,
                maximum = ActivityService.MAX_PAGE.toLong(),
                default = ActivityService.DEFAULT_PAGE.toLong(),
            ),
        ),
    ),
    "activityDetail" to OperationNotes(
        summary = "Read one activity",
        description = "The full activity: summary, laps, splits and best efforts. `404 NOT_FOUND` for an unknown " +
            "or deleted activity.",
        params = mapOf("id" to ParamNote("The activity's id.")),
    ),
    "activityStreams" to OperationNotes(
        summary = "Read an activity's time series",
        description = "For charts and maps, downsampled so each series keeps its shape. A missing sample is `null`.",
        params = mapOf(
            "id" to ParamNote("The activity's id."),
            "metrics" to ParamNote("Comma-separated metrics, e.g. `HR,SPEED`, in any case. All of them when omitted."),
            "maxPoints" to ParamNote(
                "The most points per series.",
                minimum = ActivityService.MIN_POINTS.toLong(),
                maximum = ActivityService.MAX_POINTS.toLong(),
                default = ActivityService.DEFAULT_POINTS.toLong(),
            ),
        ),
    ),
    "activityChange" to OperationNotes(
        summary = "Name an activity and add a note",
        description = "Both as they should be from now on: a null or blank note takes it away. `400 VALIDATION_FAILED` for a blank name, " +
            "or one over 100 characters, or a note over 1000.",
    ),
    "activityAddPhoto" to OperationNotes(
        summary = "Add a photo to an activity",
        description = "`400 VALIDATION_FAILED` on `file` unless it is a JPEG of at most 1 MB and 2048 pixels a side. `409` once it has 6.",
        params = mapOf("file" to ParamNote("The JPEG, already scaled.")),
    ),
    "activityPhoto" to OperationNotes(
        summary = "Read a photo of an activity",
        description = "A JPEG. It never changes under its id.",
        fileResponse = "image/jpeg",
    ),
    "activityRemovePhoto" to OperationNotes(
        summary = "Remove a photo from an activity",
        description = "Its file is deleted too.",
    ),
    "activityDelete" to OperationNotes(
        summary = "Delete an activity",
        description = "It disappears from lists, and other devices learn about it from `/sync/changes`. " +
            "`404 NOT_FOUND` when it does not exist or is already deleted.",
        params = mapOf("id" to ParamNote("The activity's id.")),
    ),
    "activityRecords" to OperationNotes(
        summary = "Read your personal records",
        description = "Your fastest times over standard distances, and your longest run.",
    ),
    "syncChanges" to OperationNotes(
        summary = "Changes since your last sync",
        description = "For the app's offline copy: what changed after `since`, oldest first. Keep `nextSince` and " +
            "send it next time; when `hasMore` is true, ask again straight away.",
        params = mapOf(
            "since" to ParamNote("The `nextSince` of your previous call; 0 for everything.", minimum = 0),
            "limit" to ParamNote("The most changes per response.", minimum = 1, maximum = SyncController.MAX_LIMIT.toLong()),
        ),
    ),
    "planCreateDraft" to OperationNotes(
        summary = "Generate a plan draft",
        description = "Makes a running plan from your goal and inputs, worked out before the response; nothing is on the " +
            "calendar until you approve it. Inputs you leave out come from your profile (rest days) or are measured from " +
            "your runs of the last 4 weeks (weekly time, longest run); `inputs` says which. `400 VALIDATION_FAILED` " +
            "explains each input that does not work, e.g. a race too soon for its distance.",
    ),
    "planList" to OperationNotes(
        summary = "List your plans",
        description = "Newest first, drafts included; at most 100.",
    ),
    "planRunningZones" to OperationNotes(
        summary = "Read your heart rate zones and paces",
        description = "The heart rate zones are Garmin's where it has sent them, otherwise shares of your max heart rate. " +
            "The paces are calculated from the runs of the last six weeks: easy from what you ran in zone 2, tempo and " +
            "intervals from your best effort; null when those runs don't show them.",
    ),
    "planLength" to OperationNotes(
        summary = "Ask how long to train for a race",
        description = "An estimate from your weekly running, your longest run and, with a target time, your best " +
            "effort of the last six weeks (or Garmin's time for the race, where you set it). `weeks` is where a race day can start, not a limit.",
        params = mapOf(
            "goal" to ParamNote("The race; general fitness has none."),
            "targetTimeSeconds" to ParamNote("The finish time you aim for, if any."),
        ),
    ),
    "planGet" to OperationNotes(
        summary = "Read a plan",
        description = "Every calendar week from the Monday of its first day to its last day, with its workouts and the " +
            "planned (estimated) and actual (measured) running volume.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planLetterGet" to OperationNotes(
        summary = "Read the letter to race day",
        description = "`letter` is null when none was written. Its `text` is left out until race day has come in your time zone.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planLetterWrite" to OperationNotes(
        summary = "Write a letter to race day",
        description = "Once a plan, 1 to 4000 characters, before its race day; it can't be changed or read until then. " +
            "`409 INVALID_STATE` when it has one, has no race, or race day has come.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "journeyAll" to OperationNotes(
        summary = "List your journeys",
        description = "The city you are running to, and those you reached; newest first. How far you are is the distance of " +
            "your runs since `startsAt`, which the app adds up.",
    ),
    "journeyCities" to OperationNotes(
        summary = "Cities to run to",
        description = "Those whose name starts with `q`, in any spelling, largest first; without it, the capitals nearest to " +
            "your latest run outside. From GeoNames (CC BY 4.0).",
        params = mapOf("q" to ParamNote("The start of a city's name.")),
    ),
    "journeyStart" to OperationNotes(
        summary = "Set off to a city",
        description = "The road starts in the town nearest to your latest run outside, or where the last journey arrived, and " +
            "takes the place of one still under way. `409 INVALID_STATE` without a run to start from, or a road that goes " +
            "there; `503 ROADS_UNAVAILABLE` when the road can't be looked up. The road service hears two cities' centres only.",
    ),
    "journeyDelete" to OperationNotes(
        summary = "Give up a journey",
        description = "Your runs stay as they are.",
        params = mapOf("id" to ParamNote("The journey's id.")),
    ),
    "planApprove" to OperationNotes(
        summary = "Approve a draft",
        description = "Puts its workouts on the calendar and deletes your other drafts. `409 PLAN_ALREADY_ACTIVE` while " +
            "another plan is active or paused; `409 INVALID_STATE` for a plan that is not a draft, or a draft whose first " +
            "day has passed.",
        params = mapOf("id" to ParamNote("The draft's id.")),
    ),
    "planSetStrength" to OperationNotes(
        summary = "Set strength days",
        description = "Plans strength anew from today on, around the runs as they are: up to `perWeek` a week, once late in the plan and none in " +
            "the last week before the race. What was done or skipped stays. `409 INVALID_STATE` unless a draft or active.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planPause" to OperationNotes(
        summary = "Pause a plan",
        description = "`409 INVALID_STATE` unless the plan is active.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planResume" to OperationNotes(
        summary = "Resume a paused plan",
        description = "A race plan carries on as it was: the race day stays. A general-fitness plan moves the weeks that " +
            "had not started when it was paused to start on the first Monday from today. `409 INVALID_STATE` unless paused.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planReshape" to OperationNotes(
        summary = "Build the rest of a plan anew",
        description = "From the next Monday on (today's while nothing was run yet), starting from what was run lately: with other " +
            "days, or other wishes. Its weeks, phases and last day stay, and so do the race and what is done. Fields left " +
            "out stay as they are. `409 INVALID_STATE` unless the plan is active, during a break, when no week is left, and " +
            "for a first 5 km.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planDelete" to OperationNotes(
        summary = "Delete a draft or abandon a plan",
        description = "A draft is deleted. An active or paused plan is abandoned: its planned workouts from today on are " +
            "removed, and the rest stays as history. `409 INVALID_STATE` for a plan that has ended.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planDeletePast" to OperationNotes(
        summary = "Delete a plan that is over",
        description = "For good, with its workouts and breaks. The activities stay. `409 INVALID_STATE` while the plan is " +
            "a draft, active or paused.",
        params = mapOf("id" to ParamNote("The plan's id.")),
    ),
    "planAdviceGet" to OperationNotes(
        summary = "Read what the plan suggests changing",
        description = "At most one suggestion, from fixed rules and measured values: a hard day after a rough night, a missed " +
            "hard session or long run, or paces the last sessions show to be too slow or too fast. None during a break. " +
            "Nothing changes until it is accepted.",
        params = mapOf("reshape" to RESHAPE),
    ),
    "planAdviceAccept" to OperationNotes(
        summary = "Make the suggested change",
        description = "Answers with what is suggested after it. `409 INVALID_STATE` when the plan changed since it was read.",
        params = mapOf("reshape" to RESHAPE),
    ),
    "planAdviceDecline" to OperationNotes(
        summary = "Keep the plan as it is",
        description = "The same change isn't suggested again. `409 INVALID_STATE` when the plan changed since it was read.",
        params = mapOf("reshape" to RESHAPE),
    ),
    "planAdviceStartBreak" to OperationNotes(
        summary = "Take days off",
        description = "Skips what is planned on those days. After a week or more off, or after being sick, the first runs " +
            "back are easy and shorter. `409 INVALID_STATE` without an active plan, or while another break is open.",
    ),
    "planAdviceEndBreak" to OperationNotes(
        summary = "End a break early",
        description = "From today on, the workouts it changed are as they were, but for an easier start if the days " +
            "already taken ask for one.",
        params = mapOf("id" to ParamNote("The break's id.")),
    ),
    "calendarGet" to OperationNotes(
        summary = "Read the calendar",
        description = "Whole weeks, Monday to Sunday, covering `from` to `to`: planned workouts (drafts left out), " +
            "activities on their local day, rest days of the current plan, and each week's phase and running volume.",
        params = mapOf(
            "from" to ParamNote("The first day, an ISO date such as `2026-12-14`.", required = true, format = "date"),
            "to" to ParamNote(
                "The last day, at most ${CalendarService.MAX_DAYS - 1} days after `from`.",
                required = true,
                format = "date",
            ),
        ),
    ),
    "scheduledWorkoutCreate" to OperationNotes(
        summary = "Add a workout",
        description = "A workout of your own on a day, today or later. `400 VALIDATION_FAILED` lists problems in the " +
            "definition by path, e.g. `definition.steps[1].target`.",
        responseHeaders = mapOf("ETag" to "$WORKOUT_ETAG Send it back in `If-Match` when changing it."),
    ),
    "scheduledWorkoutGet" to OperationNotes(
        summary = "Read a workout",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to "$WORKOUT_ETAG Send it back in `If-Match` when changing it."),
    ),
    "scheduledWorkoutUpdate" to OperationNotes(
        summary = "Move or change a workout",
        description = "Only a planned workout changes, to a day from today on (within its plan's dates); a plan's race " +
            "stays on the race day. `428 PRECONDITION_REQUIRED` without `If-Match`; `412 VERSION_CONFLICT` when another " +
            "device changed it first.",
        params = mapOf(
            "id" to ParamNote("The workout's id."),
            "If-Match" to ParamNote("The `ETag` of the version you edited: `\"3\"`, `W/\"3\"` or `3`.", required = true),
        ),
        responseHeaders = mapOf("ETag" to "The new version. $WORKOUT_ETAG"),
    ),
    "scheduledWorkoutSkip" to OperationNotes(
        summary = "Skip a workout",
        description = "`409 INVALID_STATE` unless it is planned.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to "The new version. $WORKOUT_ETAG"),
    ),
    "scheduledWorkoutUnskip" to OperationNotes(
        summary = "Plan a skipped workout again",
        description = "`409 INVALID_STATE` unless it is skipped.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to "The new version. $WORKOUT_ETAG"),
    ),
    "scheduledWorkoutSetFeeling" to OperationNotes(
        summary = "Say how a workout felt",
        description = "Null takes it back. `409 INVALID_STATE` unless it is completed.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to "The new version. $WORKOUT_ETAG"),
    ),
    "scheduledWorkoutDelete" to OperationNotes(
        summary = "Delete a workout",
        description = "A plan's race cannot be deleted (`409 INVALID_STATE`): abandon the plan instead. A completed " +
            "workout's activity is free to complete another.",
        params = mapOf("id" to ParamNote("The workout's id.")),
    ),
    "scheduledWorkoutMatch" to OperationNotes(
        summary = "Complete a workout with an activity",
        description = "For a run the import did not match by itself, or matched to the wrong workout. The activity must " +
            "be yours, of the same sport and within 7 days of the workout (`400`: `activityId` `NOT_FOUND`, `OTHER_SPORT`, " +
            "`TOO_FAR_APART`). `409 INVALID_STATE` unless the workout is planned; `409 ALREADY_MATCHED` when the activity " +
            "completes another workout. Compares it step by step; see the comparison.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to "The new version. $WORKOUT_ETAG"),
    ),
    "scheduledWorkoutUnmatch" to OperationNotes(
        summary = "Undo a workout's match",
        description = "Planned again, and that activity is not suggested for it again. `409 INVALID_STATE` unless it is completed.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to "The new version. $WORKOUT_ETAG"),
    ),
    "scheduledWorkoutDecline" to OperationNotes(
        summary = "Decline a suggested activity",
        description = "\"That was not this workout\": the activity is not suggested for it again. It can still be matched " +
            "by hand. Returns the workout with its next suggestion, if any.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("ETag" to WORKOUT_ETAG),
    ),
    "scheduledWorkoutComparison" to OperationNotes(
        summary = "Compare a completed workout with its activity",
        description = "Planned steps against what was recorded, worked out when it was matched: what was done in each " +
            "step (measured), whether it was done, and time on target (calculated from the samples). `409 INVALID_STATE` " +
            "unless the workout is completed.",
        params = mapOf("id" to ParamNote("The workout's id.")),
    ),
    "scheduledWorkoutFitFile" to OperationNotes(
        summary = "Download a workout for a Garmin watch",
        description = "The workout as a FIT workout file, which Garmin watches and bike computers play step by step. A " +
            "repeat inside a repeat is written out, a pace without a tolerance gets ± 5 s/km, and heart-rate zones become " +
            "beats per minute (percentages without a max heart rate in the profile). `400` when the file can't hold the " +
            "workout: a swim step with a target.",
        params = mapOf("id" to ParamNote("The workout's id.")),
        responseHeaders = mapOf("Content-Disposition" to "`attachment` with a file name for the FIT file."),
        fileResponse = "application/vnd.ant.fit",
    ),
    "progressProgress" to OperationNotes(
        summary = "Read your progress",
        description = "Your running over the last 12, 26 or 52 weeks, oldest first and this week last: runs, time, " +
            "distance and pace a week (measured; pace calculated), weeks with running and streaks, daily fitness, fatigue " +
            "and form from activity loads, the VO2max the best effort of the 12 weeks before each week implies and Garmin's own, race times " +
            "predicted from today's estimate, and your records. Calculated values name their method; what can't be " +
            "known is empty, and `notes` say why.",
        params = mapOf("weeks" to ParamNote("12 (the default), 26 or 52.")),
    ),
    "progressSetGarminPrediction" to OperationNotes(
        summary = "Set a race time Garmin predicts",
        description = "Garmin shows its predicted race times on the watch and in Garmin Connect but doesn't send them " +
            "to other apps, so this keeps what the user copied from there, with the day. One distance at a time: 5 km, " +
            "10 km, half marathon or marathon; without `seconds` its time is taken away. Answers with all of them.",
    ),
    "gymAll" to OperationNotes(
        summary = "List what you lifted",
        description = "Every strength activity with a log, newest first.",
    ),
    "gymWatchSets" to OperationNotes(
        summary = "The sets your watch counted",
        description = "Read from the activity's original file: its working sets in order, without the rests. Repetitions and the exercise are " +
            "the watch's own guesses. Empty when the file has none.",
        params = mapOf("id" to ParamNote("The strength activity's id.")),
    ),
    "gymSave" to OperationNotes(
        summary = "Write down what you lifted",
        description = "Replaces the activity's whole log; no exercises takes it away. Each set has `reps` or `seconds`; `weightKg` is null " +
            "without one. Answers with every session, as `GET /gym`.",
        params = mapOf("id" to ParamNote("The strength activity's id.")),
    ),
    "streetsAll" to OperationNotes(
        summary = "The streets of your town, and those you ran",
        description = "The town is the one nearest to where most of your runs start. Its streets come from OpenStreetMap, looked up once with " +
            "the town's centre; until they are here `status` is `LOOKING`. A street counts where a run went along it, not across it.",
        params = mapOf("left" to ParamNote("Without the streets you haven't run: they are half of the answer.")),
    ),
    "streetsShare" to OperationNotes(
        summary = "Play for the streets against the others in your town, or stop",
        description = "Off until turned on. While on, `territory` counts the others who play too: a street belongs to who ran it on the most days " +
            "of the last 30. They see your name and the streets you hold, never those near where your runs start or end.",
    ),
    "townRankAll" to OperationNotes(
        summary = "The ranking of your town's runners",
        description = "The town is the one nearest to where most of your runs start. `runners` is empty until you join; then it has everyone there who " +
            "joined, most points first. A point is a whole minute run in the last 28 days; each weekly challenge done adds 15.",
    ),
    "townRankJoin" to OperationNotes(
        summary = "Join your town's ranking, or leave it",
        description = "Off until you join. Others in your town who joined then see your name and your points, nothing else.",
    ),
    "peopleFind" to OperationNotes(
        summary = "Find people by name",
        description = "By the start of any word of the name, at least 2 letters, at most 30 people. Only those who let themselves be found, and those you have to do with already.",
    ),
    "peoplePrivacy" to OperationNotes(summary = "Who sees your runs, and whether you are found by name"),
    "peopleChangePrivacy" to OperationNotes(
        summary = "Change who sees your runs, and who may follow you",
        description = "`follow` as `ANYONE` also lets in those who wait for an answer.",
    ),
    "peopleFollow" to OperationNotes(
        summary = "Follow someone, or ask to",
        description = "At once for someone anyone may follow, otherwise once they say yes; 409 when they take no new followers. Two who follow each other are friends.",
    ),
    "peopleUnfollow" to OperationNotes(summary = "Stop following someone, or take back the request"),
    "peopleRequests" to OperationNotes(summary = "Those who ask to follow you, and new followers"),
    "peopleAccept" to OperationNotes(summary = "Let someone follow you"),
    "peopleDecline" to OperationNotes(summary = "Say no to someone who asks to follow you", description = "They aren't told."),
    "peoplePerson" to OperationNotes(
        summary = "Someone's page, or your own",
        description = "The name and the counts are for anyone; the points, the runs and the lists for those the runner lets see them (`open`).",
    ),
    "peoplePhoto" to OperationNotes(
        summary = "Read someone's picture",
        description = "A JPEG. `404` without one, or when they keep it to themselves; `304` when it is still the one in `If-None-Match`.",
        params = mapOf("If-None-Match" to ParamNote("The `ETag` of the picture you have.")),
        responseHeaders = mapOf("ETag" to "Changes with every new picture."),
        fileResponse = "image/jpeg",
    ),
    "peopleFollowers" to OperationNotes(summary = "Who follows someone"),
    "peopleFollowing" to OperationNotes(summary = "Whom someone follows"),
    "peopleRemoveFollower" to OperationNotes(summary = "Take away a follower", description = "They aren't told."),
    "activityAdd" to OperationNotes(
        summary = "Add an activity by hand",
        description = "Its `source` is `MANUAL`: it is in the log and the plan, and counts for no points, streets or games.",
    ),
    "crashReport" to OperationNotes(
        summary = "Say that the app stopped by itself",
        description = "The kind of error and where in the code, without the error's own words. Kept for 90 days, at most 20 a day.",
    ),
    "friendsAll" to OperationNotes(
        summary = "You and your friends, by this week's points",
        description = "`points` are those of the last 28 days, as in the town's ranking. `opensAccounts` says whether your codes also let someone sign up.",
    ),
    "friendsInvite" to OperationNotes(
        summary = "Make a code for a friend",
        description = "It works once, for 14 days. On a server that lists who may sign up, a code from one of those listed also opens an account. " +
            "The 20 newest unused codes work; older ones stop.",
    ),
    "friendsAdd" to OperationNotes(
        summary = "Use a friend's code",
        description = "You both then see each other's name and points.",
    ),
    "friendsRemove" to OperationNotes(
        summary = "Stop being friends, for both",
        params = mapOf("id" to ParamNote("The friend's id.")),
    ),
    "friendsRival" to OperationNotes(
        summary = "Pick the friend to beat, or none",
        description = "`rival` then compares your points this week and who was ahead in each of the last 4 finished weeks. The friend isn't told.",
    ),
    "friendsShare" to OperationNotes(
        summary = "Let friends see your runs, or stop",
        description = "Off until you turn it on. They see the day, distance and time of the last 14 days' runs. With `racing` they can also race them, which shows the way, but never near where a run starts or ends.",
    ),
    "friendsSeason" to OperationNotes(summary = "How you and your friends did in the season that ended last", description = "By the most points each had on a day of it."),
    "friendsAwards" to OperationNotes(summary = "What you won in seasons that are over", description = "Kept from the first look at the season's end."),
    "friendsCheer" to OperationNotes(
        summary = "Cheer a friend's run, or take it back",
        params = mapOf("id" to ParamNote("The run's id, from `runs`.")),
    ),
    "friendsSay" to OperationNotes(
        summary = "Write a few words under a run",
        description = "Under a friend's shared run, or your own. At most 140 characters. Only the runner, you and your own friends are shown to you.",
        params = mapOf("id" to ParamNote("The run's id.")),
    ),
    "friendsUnsay" to OperationNotes(
        summary = "Take a comment away",
        description = "Your own, or anyone's under your own run.",
        params = mapOf("id" to ParamNote("The comment's id.")),
    ),
    "friendsGhost" to OperationNotes(
        summary = "A friend's run to race",
        description = "The way and when they were where, for runs with `canRace`. Both ends are left out, so that no one's door shows. `422` when too little is left.",
        params = mapOf("id" to ParamNote("The run's id, from `runs`.")),
    ),
    "friendsAskBattle" to OperationNotes(
        summary = "Ask a friend's crew for a battle",
        description = "Once they say yes, the next whole week decides: the crew that runs more of its own goal wins. An ask ends after 7 days.",
    ),
    "friendsAnswerBattle" to OperationNotes(
        summary = "Say yes or no to a battle",
        description = "Anyone in the crew can. The crew that asked takes it back with no. `409` when one of the two has a battle that week.",
        params = mapOf("id" to ParamNote("The battle's id.")),
    ),
    "friendsStartCrew" to OperationNotes(
        summary = "Start a crew",
        description = "Up to 8 runners with one distance to run together each week, a little more than their usual weeks add up to. You leave the crew you were in.",
    ),
    "friendsCrew" to OperationNotes(
        summary = "Join a friend's crew, or leave yours",
        description = "Everyone in it sees each other's name and this week's distance. A crew goes when its last runner leaves.",
    ),
    "friendsOwnGhost" to OperationNotes(
        summary = "Your own run to race",
        description = "As `friendsGhost`, from door to door. Part of Plus.",
        params = mapOf("id" to ParamNote("The run's id.")),
    ),
    "friendsReplays" to OperationNotes(
        summary = "Your run beside those of friends",
        description = "The longest stretch your run and a friend's have in common, one for each friend whose runs may be raced. Only runs of the last 28 days, and never near where theirs start or end.",
        params = mapOf("id" to ParamNote("The id of your run.")),
    ),
    "friendsLive" to OperationNotes(
        summary = "Show a run while it goes on",
        description = "Sent every half minute: how far and how long, never where. Answers with the cheers after `heard`. `done` ends it; ten minutes without a word do too. Part of Plus.",
    ),
    "friendsShout" to OperationNotes(
        summary = "Cheer a friend who is out running",
        description = "Their phone says it out loud. At most 5 a run.",
        params = mapOf("id" to ParamNote("The friend's id, from `live`.")),
    ),
    "friendsStartRelay" to OperationNotes(
        summary = "Start a relay in your crew",
        description = "Everyone in the crew runs `legM` once, in a random order. The baton goes on when a run begun after it came holds that distance. Part of Plus for who starts it.",
    ),
    "friendsStopRelay" to OperationNotes(summary = "End your crew's relay", description = "Anyone in the crew can."),
    "townPlayAll" to OperationNotes(
        summary = "The segments and this week's hidden spot in your town",
        description = "The others are those who play for the streets too. The circle around the spot gets smaller every day. Part of Plus.",
    ),
    "townPlayPick" to OperationNotes(
        summary = "Make a part of your run a segment",
        description = "300 m to 5 km, at most 5 of your own, for those who play in town. `422` near where the run starts or ends. Part of Plus.",
    ),
    "townPlayDrop" to OperationNotes(summary = "Take your segment away", description = "Its times go too.", params = mapOf("id" to ParamNote("The segment's id."))),
    "accountAgree" to OperationNotes(summary = "Agree to the terms", description = "And to the app using the health data you give it. The version you agreed to is in `GET /me/account`."),
    "safetyReport" to OperationNotes(summary = "Report someone, or their comment", description = "The server's admins see it. At most 20 a day."),
    "phoneHealthTake" to OperationNotes(summary = "Send what the phone's health app has", description = "Days replace those there were, and are shown where Garmin has nothing. An activity comes in once, and not when another from that time is there."),
    "phoneHealthForget" to OperationNotes(summary = "Take those days away", description = "The activities stay."),
    "safetyLinkGet" to OperationNotes(summary = "The address of your safety page", description = "`/watch/{token}` on this server, open to whoever has it: whether you are out running, and that you finished."),
    "safetyLinkMake" to OperationNotes(summary = "Make a new safety page address", description = "The one before stops working."),
    "safetyLinkDrop" to OperationNotes(summary = "Take the safety page away"),
    "safetyLinkHear" to OperationNotes(summary = "Say how the run is going", description = "For the safety page. Where you are is shown there only after 15 minutes without a word, and forgotten when the run is done."),
    "safetyBlocked" to OperationNotes(summary = "Whom you blocked"),
    "safetyBlock" to OperationNotes(summary = "Block someone", description = "You stop being friends, neither sees the other anywhere, and their comments under your runs go. They aren't told."),
    "safetyUnblock" to OperationNotes(summary = "Take a block back", description = "It doesn't make you friends again.", params = mapOf("id" to ParamNote("Their id."))),
    "adminOverview" to OperationNotes(summary = "Counts, switches and what admins did last"),
    "adminPeople" to OperationNotes(
        summary = "Accounts, 50 at a time", description = "Without routes or health data.",
        params = mapOf(
            "q" to ParamNote("A part of the name or the email."),
            "show" to ParamNote("Whom: `ACTIVE` opened the app in the last 7 days, `QUIET` not in the last 30."),
            "sort" to ParamNote("The order."),
            "from" to ParamNote("How many to pass over."),
        ),
    ),
    "adminPerson" to OperationNotes(summary = "One account", description = "Counts, friends, crew, what is linked, reports, and what admins did.", params = mapOf("id" to ParamNote("The account's id."))),
    "adminExport" to OperationNotes(summary = "Every account, for a file", description = "The log says who asked."),
    "adminNumbers" to OperationNotes(summary = "New accounts, people and activities by day", description = "And what people use. Days are UTC.", params = mapOf("days" to ParamNote("How many days, 7 to 365."))),
    "adminServer" to OperationNotes(summary = "How the server is doing", description = "Memory, disk, requests, the slowest addresses, and the last warnings since it started."),
    "adminCrashes" to OperationNotes(summary = "Where the apps stopped by themselves in the last 90 days", description = "Alike ones together, the latest first."),
    "adminLog" to OperationNotes(summary = "What admins did, the newest first", description = "50 at a time.", params = mapOf("before" to ParamNote("Only those with a lower `n`."))),
    "adminCrews" to OperationNotes(summary = "Crews with their runners"),
    "adminChangeCrew" to OperationNotes(summary = "Clear a crew's name, or close it", params = mapOf("id" to ParamNote("The crew's id."))),
    "adminChange" to OperationNotes(
        summary = "Do something about an account",
        description = "The owner's and your own can't be changed. Only the owner changes admins. `DELETE` needs their email in `confirm`; `GIVE_PLUS` lasts `days`.",
        params = mapOf("id" to ParamNote("The account's id.")),
    ),
    "adminReports" to OperationNotes(summary = "Open reports, the oldest first", params = mapOf("settled" to ParamNote("Those already settled instead, the newest first."))),
    "adminSettle" to OperationNotes(summary = "Settle a report", description = "And the others about the same thing.", params = mapOf("id" to ParamNote("The report's id."))),
    "adminTurn" to OperationNotes(summary = "Turn a switch", description = "Counts at once, over the server's own settings. `409` when the server can't do it."),
    "adminOnline" to OperationNotes(summary = "Who has the app in front of them now", description = "Those who asked for the news in the last five minutes. Kept in memory only."),
    "adminTell" to OperationNotes(summary = "Show a message on everyone's Home", description = "For `days`, 1 to 30, in place of the one before."),
    "adminUntell" to OperationNotes(summary = "Take the message down"),
    "newsNews" to OperationNotes(summary = "The message for everyone, if there is one", description = "The app asks every two minutes while it is in front, which is also how the admin panel knows who is online."),
    "plusGive" to OperationNotes(summary = "Give a friend 30 days of Plus", description = "To one of `giveTo`: someone who pays can give one a month, to friends who never had it. `409` otherwise."),
    "plusPlus" to OperationNotes(
        summary = "Whether FitPlatform Plus is unlocked for you",
        description = "`free` on a server that doesn't ask for it, and for its owner. `account` goes to the store with a purchase.",
    ),
    "plusBought" to OperationNotes(
        summary = "Unlock Plus with a purchase",
        description = "Google Play is asked about its token; Apple's signed transaction is checked here. `422` when it isn't yours or is over, `503` when the store can't be asked.",
    ),
    "mapTile" to OperationNotes(
        summary = "A tile of the map, as older apps draw it",
        description = "Needs no token. In the OpenMapTiles layout: the server's own where it has one, otherwise a `302` to OpenFreeMap's; `503` while that can't be asked.",
        params = mapOf("z" to ParamNote("Zoom, 0 to 14."), "x" to ParamNote("Column."), "y" to ParamNote("Row, from the north.")),
        fileResponse = "application/x-protobuf",
        redirect = "The tile at OpenFreeMap.",
    ),
    "mapStreets" to OperationNotes(
        summary = "A tile of the map",
        description = "Needs no token. In the Shortbread layout: the server's own where it has one, otherwise a `302` to VersaTiles'. The data is OpenStreetMap's, which has to be named beside the map.",
        params = mapOf("z" to ParamNote("Zoom, 0 to 14."), "x" to ParamNote("Column."), "y" to ParamNote("Row, from the north.")),
        fileResponse = "application/x-protobuf",
        redirect = "The tile at VersaTiles.",
    ),
    "weatherForecast" to OperationNotes(
        summary = "The weather",
        description = "By the hour for about three days and by the day for about two weeks, worked out by the server from the American weather service's model. `503` while there is no forecast.",
        params = mapOf("lat" to ParamNote("Latitude; a tenth of a degree is enough."), "lng" to ParamNote("Longitude, the same."), "zone" to ParamNote("The time zone the days are told in, such as `Europe/Belgrade`.")),
    ),
    "mapLetters" to OperationNotes(
        summary = "Letters for the map's names",
        description = "Needs no token. The server's own, or a `302` to OpenFreeMap's.",
        params = mapOf("font" to ParamNote("A font, such as `Noto Sans Regular`."), "range" to ParamNote("Characters, such as `0-255`.")),
        fileResponse = "application/x-protobuf",
        redirect = "The letters at OpenFreeMap.",
    ),
    "streetsOne" to OperationNotes(
        summary = "One street of your town",
        description = "The days you ran it, who has it and how many runs decide it. Of others never a day.",
        params = mapOf("name" to ParamNote("The street's name, as the map has it.")),
    ),
    "streetsRun" to OperationNotes(
        summary = "The streets a run of yours took and saved",
        description = "Seen on its day. Empty for a run more than a week ago.",
        params = mapOf("id" to ParamNote("The run's id.")),
    ),
    "streetsRoutes" to OperationNotes(
        summary = "Loops through streets you haven't run",
        description = "Up to three loops of about `meters`, best first, or one through an `area` of the town, along what isn't yours there. From where your latest runs usually start, along the streets of your town. " +
            "Worked out from the map alone: nobody checked the traffic. Empty until the town's streets are here.",
        params = mapOf("meters" to ParamNote("How long, 2000 to 30000; not with an area."), "area" to ParamNote("The id of an area, from the territory."), "loose" to ParamNote("Past your streets that go soon, while one run saves any; otherwise through new ones.")),
    ),
    "shoeAll" to OperationNotes(
        summary = "List your shoes",
        description = "In use first (the default first), then retired; each oldest first. `distanceM` is what the shoe " +
            "had run before it was added plus every run done in it.",
    ),
    "shoeAdd" to OperationNotes(
        summary = "Add a shoe",
        description = "The first shoe becomes the default: new runs get it from the day it was added. A name of 1 to 60 " +
            "characters; `startDistanceM` from 0 to 10,000 km. At most 50 shoes.",
    ),
    "shoeChange" to OperationNotes(
        summary = "Change a shoe",
        description = "Only what is set changes. `isDefault: true` makes it the default in place of another; a retired " +
            "shoe can't be the default, and retiring the default leaves none.",
    ),
    "shoeDelete" to OperationNotes(
        summary = "Delete a shoe",
        description = "Its runs stay, without a shoe.",
    ),
    "shoeSetOnActivity" to OperationNotes(
        summary = "Set the shoe a run was done in",
        description = "`shoeId` null takes it away. Answers with the shoe now set, or an empty object.",
    ),
    "coachSnapshot" to OperationNotes(
        summary = "Read the athlete snapshot",
        description = "What the coach knows about you, built by fixed rules from your profile, activities, plans and " +
            "workouts: body, heart rate and zones, the last 8 weeks of running, fitness estimates, training load, records, " +
            "race results and how planned workouts went. Each number says where it came from: `MEASURED`, `CALCULATED` " +
            "(with the method), `USER_ENTERED`, or `MISSING` with the reason, never filled in. `missing` lists every " +
            "missing fact by its path.",
    ),
    "coachReview" to OperationNotes(
        summary = "Run the weekly review now",
        description = "The coach's language model reads your snapshot and your calendar from last Monday to the end of next " +
            "week, and answers with a summary, the facts it relied on (`citations`), what it doesn't know (`unknowns`) " +
            "and changes for the coming days, if any. The answer must follow the schema and the training rules (weekly " +
            "volume, long run, hard sessions, rest and recovery, taper); one that doesn't is sent back once with what was " +
            "wrong. The result is `PENDING` with changes, or a `NOTE` without; a newer review makes a waiting one " +
            "`STALE`. Nothing changes until you apply it. `503 COACH_NOT_CONNECTED` when no model is set up; " +
            "`502 COACH_UNAVAILABLE` when the model fails or no answer passes; `429 RATE_LIMITED` (with `Retry-After`) " +
            "after a few reviews in 24 hours.",
    ),
    "coachProposals" to OperationNotes(
        summary = "List the coach's proposals",
        description = "Your latest proposals, newest first. A pending one whose days have passed is shown `STALE`.",
    ),
    "coachApply" to OperationNotes(
        summary = "Apply a proposal",
        description = "Makes its changes to your calendar, all or none. A workout it changes must be as it was when " +
            "proposed, and the result must still keep the training rules; otherwise the proposal becomes `STALE` and " +
            "the answer is `409` saying why.",
    ),
    "coachDismiss" to OperationNotes(summary = "Dismiss a proposal", description = "Nothing changes; it stays listed as `DISMISSED`."),
    "integrationList" to OperationNotes(
        summary = "List connections to other services",
        description = "One entry per service, connected or not. `configured` is whether there is a key to use for you; " +
            "`capabilities` says what works through it today. With the owner's Garmin Personal API key `activityImport` is " +
            "true for them. `takesKey` is whether you can give one here. Keys and tokens are never sent.",
    ),
    "integrationConnectGarmin" to OperationNotes(
        summary = "Start connecting Garmin",
        description = "Answers the address of Garmin's sign-in page, with a PKCE challenge (S256) and a `state` that " +
            "works once, for 10 minutes. Open it in the system browser; Garmin then sends it to the callback. " +
            "With the owner's Personal API key there is no page: the key is checked and the address is the app's own " +
            "link, with the result. `503 GARMIN_NOT_CONFIGURED` when this server has no Garmin key.",
    ),
    "integrationSetGarminKey" to OperationNotes(
        summary = "Give your Garmin Personal API key",
        description = "Checks the key from Garmin Connect (Settings → Personal API token) with Garmin, keeps it " +
            "encrypted, and starts the sync; also to replace one that ended. Only for the server's owner, where " +
            "`takesKey` is true. `400 GARMIN_KEY_REFUSED` when Garmin doesn't accept it and `502 GARMIN_UNAVAILABLE` " +
            "when it can't be reached: nothing changes. `503 GARMIN_NOT_CONFIGURED` when this server can't take one. " +
            "Send no `Idempotency-Key`: the server keeps no fingerprint of a request carrying a key.",
    ),
    "integrationSyncGarmin" to OperationNotes(
        summary = "Check Garmin for new activities",
        description = "Asks Garmin for the newest activities and imports those that aren't here yet, for up to about " +
            "15 seconds. The server also does this by itself every 10 minutes, and older activities follow a few at a " +
            "time. `checked` is false when there is no connection, or Garmin can't be asked right now; the reason is " +
            "`lastError` in the list of connections.",
    ),
    "integrationGarminCallback" to OperationNotes(
        summary = "Finish connecting Garmin",
        description = "Garmin's redirect target, opened by the browser, not called by the apps. Exchanges the code " +
            "for tokens and sends the browser back to the app: `?result=connected`, or `?result=error&reason=` " +
            "`denied`, `expired`, `exchange_failed`, `provider_error` or `not_configured`. No token is needed: the " +
            "`state` names the account.",
        params = mapOf(
            "state" to ParamNote("The `state` from the sign-in address."),
            "code" to ParamNote("The authorization code, when you allowed access."),
            "error" to ParamNote("Garmin's OAuth error, e.g. `access_denied`, when you didn't."),
        ),
        responseHeaders = mapOf("Location" to "The app's own link, with the result."),
    ),
    "integrationDisconnectGarmin" to OperationNotes(
        summary = "Disconnect Garmin",
        description = "Stops the sync and forgets the tokens and the key given in the app; activities already imported stay. Garmin isn't told: " +
            "also remove the app's access, or the Personal API key, in Garmin Connect's settings.",
    ),
    "intervalsStatus" to OperationNotes(
        summary = "intervals.icu: the connection",
        description = "The connection to intervals.icu, which sends the next 7 days of its calendar on to Garmin " +
            "Connect. `available` is false when this server can't keep a key (no token encryption key). `upcoming` " +
            "counts the coming workouts on your intervals.icu calendar, `plans` and `workouts` are what you chose to send, " +
            "`notSendable` the chosen ones a watch file can't hold. " +
            "The key is never sent.",
    ),
    "intervalsConnect" to OperationNotes(
        summary = "intervals.icu: connect with your API key",
        description = "Checks the personal API key (intervals.icu → Settings → Developer Settings) with intervals.icu, " +
            "and keeps it encrypted. Nothing is sent until you choose a plan or a workout. " +
            "`400 INTERVALS_KEY_REFUSED` when intervals.icu doesn't accept the key, `502 INTERVALS_UNAVAILABLE` when " +
            "it can't be reached, `503 INTERVALS_NOT_CONFIGURED` when this server can't keep a key. Send no " +
            "`Idempotency-Key`: the server keeps no fingerprint of a request carrying a key.",
    ),
    "intervalsCheck" to OperationNotes(
        summary = "intervals.icu: look again",
        description = "Asks intervals.icu now whether \"Upload planned workouts\" is ticked in its settings (`garminUpload`). " +
            "When it was just turned on, the workouts of the coming days are put on its calendar anew, so they reach Garmin.",
    ),
    "intervalsSendPlan" to OperationNotes(
        summary = "intervals.icu: send a plan",
        description = "Sends the plan's coming workouts as FIT workout files before answering. After that, new and changed " +
            "ones go out within a minute, and deleted or skipped ones are taken off. When sending fails it is tried again " +
            "by itself, and `lastError` says why. `409 INVALID_STATE` when intervals.icu isn't connected.",
    ),
    "intervalsTakeOffPlan" to OperationNotes(
        summary = "intervals.icu: take a plan off",
        description = "Takes the plan's coming workouts off your intervals.icu calendar, and sends no more of it. Done and " +
            "past workouts stay there.",
    ),
    "intervalsSendWorkout" to OperationNotes(
        summary = "intervals.icu: send a workout",
        description = "Sends this workout as a FIT workout file before answering, and its changes within a minute. `400` " +
            "when a watch file can't hold it, `409 INVALID_STATE` when intervals.icu isn't connected.",
    ),
    "intervalsTakeOffWorkout" to OperationNotes(
        summary = "intervals.icu: take a workout off",
        description = "Takes this workout off your intervals.icu calendar. One of a plan that is sent stays: take the plan off.",
    ),
    "intervalsDisconnect" to OperationNotes(
        summary = "intervals.icu: disconnect",
        description = "Takes your coming workouts off intervals.icu, when it still accepts the key, and forgets the key. " +
            "Done and past workouts stay there.",
    ),
)
