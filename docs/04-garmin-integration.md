# 4. Garmin integration: access, limits and design

Status: **research + proposal**, researched 13 Dec 2026. Garmin's detailed API docs are only visible after you join the program, so anything marked *(verify)* must be checked against them before the matching phase starts.

## 4.1 Access: what Garmin currently allows

Garmin reorganized the Connect Developer Program on **21 Oct 2026** into three tiers:

| | **Personal** | **Starter** | **Enterprise** |
|---|---|---|---|
| For | Individuals, **own data only** | Organizations building apps | Companies at scale |
| How | Self-serve key from Garmin Connect web | Application form, approval | Request after Starter |
| APIs | Activity (JSON + FIT), Health, Women's Health | Activity (JSON + FIT), Health, Women's Health, **Training**, **Courses** | All of Starter + Golf |
| Delivery | **Pull only** | **Push only** | Push or Ping/Pull |
| History backfill | — | Not included | 1 month + |
| Users | You | "Limited" (press reports say 1,000) | Unlimited |
| Cost | Free (reported) | Free (reported) | $1,000 onboarding + per-active-user monthly, from 1 Apr 2027 at the earliest (reported) |

Sources: Garmin's program overview page; costs and the user cap come from third-party reporting, not Garmin's own pages.

### What this means for the project

1. **The Training API (publishing workouts to the Garmin calendar) is not in the Personal tier.** The brief's critical feature therefore depends on **Starter approval**. The form is aimed at "businesses, organizations and other commercial entities" and asks for a privacy policy URL, a business model and expected user numbers. Garmin's FAQ quotes 1–4 weeks of integration work after approval. **Apply early, during Phase 1.** This is a decision only you can make (see the README).
2. **The Personal tier works for developing Phases 2–3 on your own account:** activity summaries and FIT files, pulled by the backend on a schedule. Its terms say the key is for tools you build for your own use and isn't for apps serving other users. Third-party reports say keys last 30 days to 1 year and tokens 24 hours with no refresh token, so expect periodic manual renewal. Garmin's public pages now confirm both: the key lasts 30, 90, 180 or 365 days, as you choose, and a token 24 hours. **Update, 19 Dec 2026:** the app is for your own use only ([06-your-part.md](06-your-part.md)), so the Personal tier is the path for activities, not just for development.
3. **Starter is push-only with no backfill.** New activities arrive by webhook from the moment a user connects. **Older history does not come through the API on Starter.** For history we offer **FIT/ZIP upload** (Garmin Connect's "export your data" includes FIT files), which also serves as the no-approval fallback.
4. **Auth.** Garmin's FAQ states all program APIs use OAuth 2.0, and Garmin's portal publishes an OAuth 2.0 PKCE spec (token endpoint `connectapi.garmin.com/di-oauth2-service/oauth/token`). Some third-party pages still describe OAuth 1.0a for the Health API. We implement **OAuth 2.0 + PKCE only**, and confirm against the docs we get with approval.
5. **Attribution.** Garmin's API brand guidelines require Garmin attribution on screens, exports and derived data built from Garmin data. See "Attribution" below for the rules and where the app follows them.
6. **Not used, ever:** unofficial libraries that log into Garmin Connect with a username and password (garth, python-garminconnect, etc.) or private endpoints. As the brief requires.

## 4.2 Integration module (`backend/modules/garmin`)

```
GarminConnectionService   OAuth PKCE start/callback, token storage (AES-GCM), disconnect/deregister
GarminWebhookController   POST /webhooks/garmin/{type} → inbound_event → 200
GarminInboundProcessor    inbound_event → jobs: FetchActivityFile, UpsertActivitySummary, HandleDeregistration…
GarminPullScheduler       Personal tier only: periodic pull of new summaries/files
GarminApiClient           typed REST client (Ktor or Spring RestClient), rate-limit aware, retries 429/5xx
GarminWorkoutConverter    WorkoutDefinition → Garmin workout JSON + capability check
GarminWorkoutPublisher    state machine over workout_synchronization
GarminCapabilities        per-tier and per-scope feature flags exposed to the app
```

A `GarminAccess` strategy (`PersonalPullAccess`, `DeveloperProgramAccess`) hides the tier difference from the rest of the system. Ingestion sees only "here is an activity summary/FIT file for user X".

**Built so far** (`backend/…/integration`): `GarminConnectionService`, without the deregistration call. It does the sign-in with PKCE (S256), exchanges the code, stores the tokens encrypted, refreshes them when they are about to expire (a refused refresh makes the connection `NEEDS_REAUTH`) and forgets them on disconnect. Its token calls are plain OAuth 2.0 (RFC 6749 and 7636) to the URLs in its settings, so nothing in it guesses at Garmin's API. In the app, the Garmin card on Profile (`GarminCard`, `GarminViewModel`) starts the sign-in in the browser and takes the result from the server's redirect back to the app (`AppLinks`). That path is for the Starter and Enterprise tiers; the rest of the list comes with one of them.

**Garmin is optional.** The phone records runs and follows planned workouts itself. Whoever has a Garmin links it under Settings → Garmin Connect, a guide in four steps (`GarminGuideScreen`) to a Personal API key of their own. Home never asks for it.

**Before a store.** Garmin says the Personal API is for people using their own data and ["not intended for commercial applications serving multiple end users"](https://developer.garmin.com/gc-developer-program/personal/personal-faq/). A key each is for this server's few people; an app in a store needs the [Connect Developer Program](https://developer.garmin.com/gc-developer-program/overview/), whose sign-in is built (above) and whose data client isn't.

**Built for the Personal tier** (20 Dec 2026), from Garmin's public documentation ([Personal API](https://developer.garmin.com/gc-developer-program/personal/personal-api/)). One key reads one person's data, so each person gives their own in the app (`GarminKeys`): kept encrypted, with its own token, pauses and sync state, and never used for anyone else. The server's settings can hold the owner's: with `GARMIN_PERSONAL_API_KEY` set, `ALLOWED_EMAILS` must be exactly one email, or the server doesn't start. The owner's key from the app is used before that one.
- **`GarminPersonalClient`** buys an access token with the key, keeps it in memory only, and buys another before its 24 hours end or when Garmin refuses it. It reads the activity list (newest first, 50 at a time) and downloads original files. Garmin documents the token request but not the answer's shape, so the usual shapes are accepted; an unknown one is logged by its field names, never its values.
- **`GarminSyncService`** runs every 10 minutes, and when the app opens or is pulled to refresh (`POST /integrations/garmin/sync`), one run at a time for each person, who share about 8 minutes of each scheduled round:
  1. The newest activities, back to the first one already known.
  2. Older ones, newest first: 20 downloads a run, half a second apart. An app asking goes ahead of them.
  3. Failed downloads again, after 10, 40, 160 minutes and so on, six tries in all.
- **Each file is imported like an upload**, with `source: GARMIN`: a file uploaded before isn't doubled, and planned workouts are matched. What came of each Garmin activity is kept (`garmin_activity`), so none is downloaded twice and one deleted here stays deleted. Activities entered by hand at Garmin have no file and are passed over.
- **Garmin's own VO2max** comes along (`GET /metrics-service/metrics/maxmet/daily/{from}/{to}`, its "generic" value, the one for running): after each new activity and every 6 hours, and the 460 days before today a month at a time. It is kept a day at a time (`garmin_vo2max`) and shown on Progress as Garmin's. Where Garmin has sent none, Progress shows this app's own estimate and says so. Records are the app's own, from your outdoor runs. Garmin's race predictions are copied from the watch by hand (Progress, "If you raced today"; `PUT /progress/garmin-predictions`, kept in `garmin_prediction`), and the app never shows its own guess in their place. The Personal API has neither (checked 2026-12-20, all 28 requests on its [Swagger page](https://developer.garmin.com/gc-developer-program/personal/swagger-docs/); an activity only says whether it holds a record, `isPR`, not which). On the watch itself Connect IQ does give Garmin's predicted 5 km, 10 km, half and marathon times ([`Toybox.Complications`](https://developer.garmin.com/connect-iq/api-docs/Toybox/Complications.html), API level 4.2.0, Forerunner 265S included), but [only to watch faces](https://developer.garmin.com/connect-iq/core-topics/complications/), not to apps: it would take a watch face of our own. Without an answer to this question the activities still come.
- **Training effect, intensity minutes and fitness age** (V19) are Garmin's own as well. An activity's training effect comes from the activity list the sync reads anyway (`aerobicTrainingEffect`, `anaerobicTrainingEffect`, `trainingEffectLabel`), put on the activity that started at the same second (two seconds either way, as the file and the list can round differently). Intensity minutes come from the daily summaries (`intensityMinutes`: moderate, vigorous, the weekly goal); this week's total counts from the first day of the week in Garmin's settings (`GET /userprofile-service/userprofile/settings`, `firstDayOfWeek`), so it matches the watch, and a vigorous minute counts twice, as [Garmin's manuals](https://www8.garmin.com/manuals/webhelp/vivoactive3/EN-US/GUID-63522E07-AD5E-4D2D-B680-3129A2300238.html) say. Fitness age is `GET /fitnessage-service/fitnessage/v2/{date}`, every 6 hours with the zones; when Garmin has none it says why (`invalidReason`), which goes to the log.
- **Sleep, HRV, Body Battery, resting heart rate and weight** come along too, from the same Personal API (`GET /sleep-service/sleep/dailySleepSummariesByDate`, `/hrv-service/hrv/daily/{from}/{to}`, `/usersummary-service/v2/dailysummaries`, `/weight-service/weight/range/{start}/{end}`): the last 3 days (weight: 14) every hour and when the app opens after 15 minutes, and the year before a month at a time. They are kept a day at a time (`garmin_health_day`), as Garmin sent them: a night of no sleep, or a value out of range, is left out, never filled in. Steps, the step goal and the average stress level come from the same daily summaries (V17); a day of 0 steps (the watch not worn) and a stress level of -1 or -2 (Garmin couldn't tell) are left out. Progress shows last night and weekly averages (`recovery`); Today shows last night. A weight newer than the profile's goes into the profile; one typed in the app stays until Garmin has a newer one.
- **Heart rate zones** come from `GET /biometric-service/heartRateZones/v2` (running's, or the default) every 6 hours, into `garmin_hr_zones`. A workout's "zone 2" is then Garmin's zone 2, in the watch's file, in intervals.icu and when a run is compared with its workout; without them, zones stay this app's own (percentages of max heart rate). Garmin's max and resting heart rate go into the profile, marked measured. The app shows the zones on Profile, in a new plan and on a workout (`GET /me/running-zones`).
- **Running paces** are not in the Personal API (checked again 2026-12-22: none of its 28 requests gives a threshold pace or pace zones), so they are worked out here from the runs Garmin sent (`RunningNow`): easy is the middle pace in Garmin's zone 2 over the mostly easy runs of the last six weeks, tempo and intervals come from the best effort in them.
- **When something is wrong:** asked to slow down (429), it waits as long as Garmin says, or 30 minutes. A refused key makes the connection `NEEDS_REAUTH` with the reason, and is tried again every 6 hours. Anything else is retried on the next run. The app shows the reason.
- **Not built:** health data, and the activity details Garmin calculates itself (training effect). Workouts can't be sent with a Personal key at all.

## 4.3 Activity sync flow (Garmin → app)

1. The watch syncs to Garmin Connect.
2. Garmin POSTs a notification to `/webhooks/garmin/activities` (Starter), or our scheduler pulls (Personal).
3. The webhook handler persists `inbound_event` with unique `(provider, type, dedup_key)`. A duplicate delivery is a no-op. It returns 200.
4. The processor enqueues `FetchActivityFile` (dedup key = Garmin activity id). The file is downloaded **immediately**, because download URLs are time-limited *(verify the window)*. It's stored in S3 under `fit/{userId}/{sha256}.fit`.
5. `ParseFit` (Garmin FIT SDK) normalizes `session/lap/record/device_info/workout/workout_step` messages into `activity`, `activity_lap`, `activity_stream` and `connected_device`, then recomputes derived metrics (splits, PRs, load) with `source=CALCULATED`.
6. **Dedup:** exact on `(source, external_id)` and FIT hash. Fuzzy against FIT uploads: same user, same sport, start ±60 s, distance ±2% → merge into one activity, keeping both sources.
7. `ActivityImported` event → planned-vs-actual matching (§4.5), PR recalculation, `change_log` entry → apps pick it up via `/sync/changes`, plus a silent push from Phase 7.
8. Every step writes `synchronization_history`. Failures retry with exponential backoff and jitter (1 m, 5 m, 30 m, 2 h, 12 h), then go DEAD and show in the app with a Retry button.

Deregistration or a permission-revoked webhook → integration status `REVOKED_BY_USER`, tokens wiped, the app shows "Reconnect".

## 4.4 Workout publishing (app → Garmin)

What we know about the Training API: it has **workouts** (steps + metadata) and **workout schedules** (a workout on a date), with CRUD on both, and the user must grant a training-import permission. Third-party integrators report that **running and cycling are well supported and open-water swimming is not**, that **there is no completion endpoint** (a scheduled workout stays until deleted), and that **changing a workout's content may require delete + recreate**. From memory of older docs *(verify)*: repeat blocks are `WorkoutRepeatStep` with a repeat count, pace and speed targets are expressed in m/s ranges, and HR targets are bpm ranges or zones.

**Converter.** `GarminWorkoutConverter.convert(def): ConversionResult` returns either the Garmin payload or a list of `Unsupported(reason)` entries. It never silently drops a step or target. The capability table (sport × duration type × target type) lives in code, is filled in from Garmin's docs, and is unit-tested exhaustively. Example: 4:20/km → 3.846 m/s; with a ±5 s tolerance the target is 3.774–3.922 m/s (4:25 → 4:15).

**Publishing state machine** (`workout_synchronization`), with one row per scheduled workout:

```
          desired=PUBLISHED                          desired=DELETED
PENDING ──► IN_FLIGHT ──► SYNCED ◄─┐        SYNCED ──► IN_FLIGHT ──► (row deleted)
   │            │                  │ edit/move
   │            ├─► FAILED (retry w/ backoff) ──► … ──► DEAD (user-visible)
   │            └─► OUTCOME_UNKNOWN (timeout after send) ──► reconcile
   └─► UNSUPPORTED (converter said no; workout stays in our calendar, app explains why)
```

- **Publish window:** only workouts in the next N days (default 14) are pushed, so a 16-week plan doesn't flood the watch, and edits to later weeks cost no API calls. A daily job extends the window.
- **Idempotency / no duplicates:** each job's dedup key is `scheduled_workout_id + definition_hash + date`. If `external_workout_id` is present we update or replace instead of creating. Every workout we create carries our ID in its description (`[fp:0193…]`). If a create times out (`OUTCOME_UNKNOWN`), the reconciler lists the user's Garmin workouts *(verify a list endpoint exists)* and adopts the one with our tag before trying again.
- **Edits:** content change → update, or delete + recreate if Garmin disallows content updates. Date move → update or recreate the schedule. Skip, delete or plan pause → delete the schedule, then the workout. Each operation is its own job; if Garmin doesn't support it, the row records why and our calendar stays authoritative.
- **Calendar dates:** scheduled on the user's local `scheduled_on` date; Garmin also schedules by date.

**Built without the Training API** (`training/fit/WorkoutFitFile`): a planned workout as a FIT workout file, written as Garmin's FIT documentation says. The app saves it, and the watch takes it by USB ([06-your-part.md](06-your-part.md), item 2).
- Repeats become FIT repeat steps. A repeat inside a repeat is written out, as Garmin documents none.
- Targets are ranges: pace in mm/s (± 5 s/km without a tolerance, as in the comparison), heart rate in bpm, and the app's own heart-rate zones in bpm from the profile's max heart rate, or in percent without one.
- What the format can't say is reported, never dropped: a target on a swim step.
- A run done from the file has one lap per step, so it lines up with the plan by itself (§4.5).

## 4.5 Planned vs actual matching

There's no completion link from Garmin, so after every import:

1. Candidates: the user's PLANNED workouts on the activity's local date (±1 day), same sport.
2. Strong signal: the FIT file of a structured workout run on the watch contains `workout` / `workout_step` messages and laps with `wkt_step_index`. The workout name carries our tag, so we match exactly and map laps to steps.
3. Otherwise score by date distance, duration and distance similarity, and lap structure. Auto-link above a confidence threshold; otherwise ask the user ("Was this your Tuesday intervals?").
4. Compliance per step: target vs actual pace/HR, % time in range, completed repetitions. Stored in `scheduled_workout.compliance`, shown in Calendar and fed to the coach.

**As built (Phase 4, `training/matching`):** steps 1, 3 and 4, for every import, with step 2 waiting for publishing (Phase 5):
- **Auto-link:** same local day only, and one lap per planned step with at least half the size (`WorkoutMatcher`). A steady workout (no repeats, one target for its active parts) is also linked when the run is at least 80 % of its planned time and distance. A run of the right size on a day with strides, intervals or a progression is not taken for that session by its size alone: it may have been an easy run instead, so the user is asked. When two workouts fit within 0.1 of each other, nothing is linked.
- **Asking the user:** a suggestion computed when workouts are read. The candidates are a day either side; the score weighs the day and the size equally. A declined or unmatched pair is remembered.
- **Lining up steps** (`WorkoutComparator`):
  - a one-step workout is the whole recording;
  - else laps with `wkt_step_index`, or one per step not all made by auto-lap, allowing one extra lap after the last step;
  - else, when every step is a time or a distance, cuts by timer time (gaps over 30 s are pauses) or distance;
  - else not lined up.
- **What is measured and what is calculated:** a step is done at 90 % of its time or distance. Time on target is calculated from samples: pace smoothed over ± 5 s, a pace without tolerance checked at ± 5 s/km, heart-rate zones from the profile's max heart rate. A step without enough readings says so.

## 4.6 How Garmin is tested without faking it

- Converter, state machine, dedup and matching: pure unit tests.
- `GarminApiClient` and webhooks: WireMock contract tests built from **real responses recorded from your account** (Personal tier now; Starter after approval), with secrets scrubbed. No hand-invented payloads.
- FIT parsing: golden-file tests on real FIT files from your watch (runs, trail, intervals, swim, strength).
- Each Garmin phase ends with a manual end-to-end check on a real watch: run → appears in the app; plan → on the watch → run it → completed and matched. A feature isn't marked done until that passes.

## 4.7 Attribution

Garmin's API Brand Guidelines (version 6.30.2025, a PDF linked from [developer.garmin.com/brand-guidelines/api-brand-guidelines](https://developer.garmin.com/brand-guidelines/api-brand-guidelines/)) apply on top of the developer program's license. Garmin may review an app for them, and not following them can suspend API access. In short:

- **Overviews** (dashboards, activity feeds, overview cards, summaries): "Garmin [device model]" directly beneath or beside the title, above the fold, visibly with the data. Never in a tooltip, footnote or something to expand. "Garmin" alone when the model isn't known.
- **Detail screens** (an activity, reports, history): the same. A list may say it once in a header, or on each entry.
- **Exports, and data sent to other systems:** the attribution goes with the data, next to it, on every page; whoever receives it must keep it.
- **Derived or combined data** (analytics, models, AI, data blended with other sources): Garmin named as a distinct or contributing source, whichever is true, without suggesting Garmin vouches for other devices' data. Garmin's own example: "Insights derived in part from Garmin device-sourced data."
- **Images and social posts:** in every image. The app has no sharing.
- **The Garmin tag logo is optional**; text is enough. If used, it is not altered, and only where Garmin data is.
- **Connecting:** the Garmin app's full name and tile ("Garmin Connect"), not shortened or restyled. The Garmin Connect badges and tile ([brand-guidelines/connect](https://developer.garmin.com/brand-guidelines/connect/)) are at least 88 px tall, unaltered, in Garmin's colors.

**What counts as Garmin data here:** an activity Garmin sent (`source: GARMIN`) or one recorded on a Garmin device (the FIT file's manufacturer). `garminSourced` and `garminAttribution` in shared-contracts decide it, for the server and the app alike. Files you import yourself aren't data Garmin licenses to us, but they get the same attribution: it is true, and it keeps one rule.

**The app no longer follows them on its screens.** Its owner, the only one who uses it, asked for the device names and Garmin notes to go (December 2026). Garmin can suspend API access over this, so they must come back before anyone else uses the app. Until then:

| Where | What it shows |
|---|---|
| Activities, an activity's page, Home, Plan, Progress | No device name and no Garmin note. |
| The coach's model | Gets the snapshot with `garminSourced`. |
| Data export | Each Garmin activity's file carries `"attribution": "Garmin Forerunner 965"`, and the README asks to keep it if the data is shared. |
| The Garmin card in Settings | Titled "Garmin Connect" in full. |

**Device names:** a FIT file names the watch in Garmin's code ("FR265_SMALL"). `garminModel` in shared-contracts turns it into the name Garmin sells it under ("Forerunner 265S"), by family, leaving out region endings. A code it doesn't know is shown as it is.

**Not done yet:**
- **The Garmin Connect tile on the connect card:** with approval, from Garmin's branding files.
