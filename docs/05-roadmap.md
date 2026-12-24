# 5. Incremental roadmap

Every phase ends with working, tested functionality on **backend + Android + iOS**. The iOS check runs on macOS CI or your Mac. A phase is "done" only when its exit check passes, and nothing that depends on Garmin access is reported done until it has worked against real Garmin.

## Phase 0: Decisions and access (now, in parallel with Phase 1)

- You decide: Garmin Starter application (who applies, privacy policy, business model), Mac/iOS build route, hosting.
- Create a Garmin Personal key for development.
- Export some real FIT files from your watch (an easy run, an interval session, a trail run, plus a swim/ride/strength if you do them). These become test fixtures.

## Phase 1: Foundation

- Monorepo, Gradle convention plugins, ktlint/detekt, GitHub Actions (Linux: backend + Android; macOS: iOS compile + `iosSimulatorArm64Test`).
- `shared-contracts` with the first DTOs and the units module.
- Backend: Spring Boot app, Flyway (identity + profile tables), auth (register/login/refresh/logout), `/me/profile`, problem+json errors, the idempotency filter, docker-compose (Postgres, MinIO).
- Mobile: KMP shared modules, Koin, Ktor client with token refresh, SQLDelight, secure token storage, design system (dark/light), 6-tab navigation shell, login/register, profile screen. The other tabs show real empty states.
- **Tests:** auth flows (Testcontainers), token rotation and reuse detection, ViewModel tests, an Android UI smoke test.
- **Exit:** register on Android and on the iOS simulator, log in, edit your profile on one, see it on the other.

### Phase 1 status (13 Dec 2026)

Built and verified on Windows:

- Backend auth + profile + idempotency: 20 integration tests against embedded PostgreSQL 18 (registration, login, refresh rotation, refresh-token reuse → family revoked, logout, profile `If-Match` 412/428, idempotent replay/reuse/in-flight).
- `shared-contracts`: 15 tests (units, validation, serialization). Mobile: domain 4, data 7 (Ktor `MockEngine` + in-memory SQLDelight: token refresh, sign-out on refresh failure, cache isolation per user, conflict refresh), designsystem 4, ViewModels 7.
- Android end to end, on the emulator against the real backend and database: register → Home → edit profile → saved (row checked in Postgres) → a second client edits through the API (and a stale `If-Match` is refused with 412) → the app shows the other client's edit after resume → dark theme → sign out (that device's refresh token revoked server-side) → sign in.

Verified in GitHub Actions (first run on 13 Dec 2026, all three jobs green):

- Linux: backend + contracts tests, and all mobile host tests plus the Android debug APK build.
- macOS (Xcode 26.3, iOS simulator SDK 26.2): the shared Kotlin code compiles for iOS, the common tests of `shared-contracts`, `domain`, `designsystem` and `shared` run on the iOS simulator and pass, and the SwiftUI app builds for the simulator with the Kotlin framework linked (`** BUILD SUCCEEDED **`). From the next run the job also prints how many iOS tests ran.

Not verified yet:

- **The iOS app runs only on a simulator in CI.** Since Phase 2 its XCUITest smoke test launches it on an iPhone simulator on every change: it signs in, saves a weight, signs out and back in, so the Keychain token store and the iOS UI run for real ("UI smoke tests" below). Not done: a real iPhone, and the cross-platform half of the exit criterion (edit on Android, see it on iOS) by hand, which needs a Mac or an iPhone. Android ↔ second API client passed.
- Known harmless warning: the iOS linker notes that Compose's bundled ICU data file was built for iOS 18.5 while the app targets iOS 16. It is a data-only object; revisit if the deployment target is raised.

Changed from the plan above:

- Testcontainers → embedded PostgreSQL (no Docker needed for tests). docker-compose has Postgres only; MinIO joins in Phase 2 with uploads (in the end SeaweedFS, see Phase 2).
- Gradle convention plugins and ktlint/detekt are deferred to Phase 2; the version catalog carries the shared versions for now.
- The automated Android UI smoke test is deferred to Phase 2 (Compose UI tests); Phase 1 was checked by hand on the emulator as described above. Done in Phase 2: see "UI smoke tests" below.

## Phase 2: Activities (no Garmin needed)

- FIT upload (single file or Garmin export ZIP) → S3 → FIT SDK parsing → activity/laps/streams/devices. Dedup by hash.
- Derived metrics: splits (1 km / 1 mi), moving time, PRs, longest run, calculated training load (marked CALCULATED).
- `/activities` list/detail/streams and `/sync/changes`. The mobile cache with offline reads.
- UI: activity list with Canvas route thumbnails and filters (type, date). Detail with a map, pace/HR/elevation/cadence charts with a shared scrub cursor, splits and laps, stats.
- **Tests:** golden FIT files, downsampling, dedup, PR calculation, repository/sync-engine tests, a map smoke test on both platforms.
- **Exit:** your real watch files imported, viewed identically on Android and iOS, and readable offline.

### Phase 2 status (13 Dec 2026)

Done: **backend activity import and API.**
- **Import:** FIT files or ZIPs of them (nested ZIPs, non-FIT files skipped and counted), parsed with Garmin's official FIT SDK, original file kept. Duplicates are detected by file hash and by same sport and start time.
- **Calculated:** moving time, 1 km and 1 mile splits, best efforts and records, and Edwards training load (labelled `CALCULATED`, needs your max HR), next to the watch's own training load (labelled `DEVICE`). Also a simplified route for thumbnails.
- **Endpoints:** list (filters, cursor paging), detail, aligned and downsampled streams, delete, records. The API changes from the plan are listed in [§3.3](03-api-contracts.md#33-activities) and [§2.3](02-data-model.md).
- **Tests:** 23 new backend tests. 13 check the parser and calculations against a generated run whose splits, efforts and load are worked out by hand; 10 run against the API and a real PostgreSQL. Also checked by hand over real HTTP on the running server, including the 100 MB upload limit.

Done: **the app's Activities tab.**
- **Sync and offline:** `GET /sync/changes` sends new and deleted activities since a cursor. The app keeps the list in its database, so it shows offline (with a note). It syncs when the tab opens, on resume and on pull-to-refresh. Sign-out clears it.
- **List:** grouped by month, newest first. Each card has a route outline, distance, moving time, pace (runs, walks, hikes) or speed, and average HR, in your units, at the watch's local time. Values the file didn't record are left out, not shown as zero. Sport filters appear once there are two sports.
- **Import from the phone:** the system file picker (Android Storage Access Framework, iOS Files), for one `.fit` or `.zip` up to 100 MB. A summary says how many files were imported, already there, failed or skipped.
- **Tests:** 2 backend sync tests, 6 app data tests (sync paging, deletes, offline, sign-out, multipart upload) and 9 formatting and screen-state tests. Checked by hand on the Android emulator: upgrade from the Phase 1 build, import, duplicate import, offline. The iOS file picker is compiled and tested only by CI on macOS; nobody has tried it on an iPhone yet.

Done: **the activity detail screen.**
- **Stats:** distance, moving and elapsed time, average and fastest pace (or speed), elevation gain and loss, average and max heart rate, cadence, power, calories, and both training loads. Calculated values say "Calculated"; the watch's own training load says "From your watch"; a note at the bottom names the recording device and explains each calculation.
- **Charts:** pace (or speed), heart rate, elevation, cadence and power, one small chart each against distance (time when the file has no complete distance). Touching any chart moves one cursor across all of them and the route, with the value of each at that point. Gaps in the recording stay gaps.
- **Map** (MapLibre, no account or key) with the route, start, finish and the chart cursor. Tap it for a full-screen map to pan and zoom. Dark or light to match the app. Until the map loads (offline with an area never viewed, or the map service down) the route shape is drawn instead, with a note after 8 seconds; the map replaces it once the connection is back. The map credit (OpenStreetMap) fades after five seconds.
- **Splits** per km or mile in your units, **laps** as the watch recorded them, **best efforts** with your top-three ranks.
- **Offline:** an opened activity is saved on the phone and opens again offline. One never opened shows its list stats and says the rest needs a connection. Deleted elsewhere: removed from the phone on the next sync or when opened.
- **Tests:** 3 app data tests (saved for offline, removed by a synced delete, removed on 404), 11 chart, formatting and screen-state tests, and a backend test for a generated 7.3 km interval run (hills, 10 laps, changing pace and heart rate) that checks laps, splits and the fastest km against the plan. Checked by hand on the Android emulator with that run: charts, cursor, splits, laps, best efforts, offline (opened and never-opened), a delete synced from the server, and upgrading from the previous build. The iOS build compiles in CI; nobody has opened the screen on an iPhone yet.

Map checks: 2 route geometry tests. By hand on the Android emulator: card and full-screen map, pan and zoom, the chart cursor on the map, the list still scrolling over the map, offline with a cached and with a never-loaded map style, the map coming back after reconnecting, dark and light. The debug APK grew from 18 MB to 66 MB with MapLibre's renderer for three CPU types; a Play Store bundle ships only one. iOS: CI compiles and links it (the Xcode spec has the linker flags MapLibre lists); nobody has seen the map on an iPhone yet.

Done: **UI smoke tests** on both platforms, in CI on every change.
- **What they do:** the real app, driven like a user, against the real backend: sign in, Home greets you by name, open the run in Activities, wait for the map to load and open it full screen, scroll to the splits, save a weight in Profile, sign out, sign back in and find the weight kept. Android: a Compose UI test on an emulator (`mobile/androidApp/src/androidTest`). iOS: an XCUITest on a simulator (`mobile/iosApp/iosAppUITests`). Both find elements by the same test tags (`TestTags` in `mobile/shared`), which iOS sees as accessibility identifiers.
- **Test server:** `./gradlew :backend:uiTestServer` runs the backend on a throwaway embedded PostgreSQL with one test account and the generated interval run. CI starts it on the runner next to the emulator or simulator.
- **CI:** a new Linux job runs the Android test on an API 34 emulator; the macOS job now builds the iOS app and runs the XCUITest instead of only building. A device problem can make Gradle report success with zero tests, so the job counts the tests that ran and fails at zero.
- **Checked:** the Android test passes on the local emulator (Pixel 8, API 31), through Gradle with the test orchestrator and repeatedly against the same server, in about 30 seconds. Writing it found one accessibility gap, now fixed: message banners ("Profile saved.") were separate pieces for screen readers; they are now one element, announced when they appear. The iOS test passes in CI on an iPhone simulator, in about 15 minutes with the app build.

Done: **S3-compatible file storage.**
- **What it does:** the original files can live in any S3-compatible bucket (AWS S3, Cloudflare R2, Backblaze B2, a self-hosted server) instead of the server's disk: `STORAGE_TYPE=s3` plus endpoint, bucket and keys (`infra/.env.example`). The local disk stays the default. With S3 the backend checks the bucket at startup and stops with a clear message if it is missing or the keys are refused, rather than failing at the first upload.
- **SeaweedFS instead of MinIO** for local development (`infra/docker-compose.yml`) and tests. MinIO's free edition was archived in 2026, with no more builds or security fixes; SeaweedFS is Apache-2.0 licensed and maintained. The production provider is still open; choosing it changes only settings.
- **Tests:** 3 backend tests against a real SeaweedFS, which CI starts. They store, read, replace (including a 6 MB file) and delete; check that a missing bucket and refused keys stop startup with a clear message; and run the whole backend with S3 storage, importing a run into the bucket and removing the file with the activity. Without an S3 server they are skipped, and CI fails if they skip there. Checked locally against SeaweedFS 4.57 on Windows.

Done: **OpenAPI document.**
- **What it is:** [`backend/openapi.json`](../backend/openapi.json), an OpenAPI 3.1 description of the 13 implemented endpoints, for API tools and client code generators. Summaries, parameter limits, which calls need a token or take `Idempotency-Key`, and the error format are included.
- **Generated from the code:** routes, parameters and status codes from Spring; JSON schemas from kotlinx.serialization, so field names, always-present fields, enums and date formats match the real JSON. The public paths and the idempotency rule are now named in the code and read by both the app and the generator. Anything the generator cannot describe fails instead of being guessed. `./gradlew :backend:updateOpenApi` rewrites it.
- **Tests:** 2 backend tests. One fails when the committed document differs from the code. The other sends real requests to all 13 operations (and two errors) and checks every request and response against the document, rejecting undocumented fields. CI also lints it with Redocly: valid, one warning (no license, as the repository has none yet).

Everything planned for Phase 2 is built. The test files are generated, not recorded on a real watch. Real files from your watch become golden tests once you share some, and the exit check needs them.

## Phase 3: Garmin connection and automatic activity sync

- OAuth 2.0 PKCE connect/disconnect, encrypted tokens, integration status screen (status, last sync, errors, retry).
- Job runner + outbox + retry/backoff + `synchronization_history`.
- **With Personal access:** a pull scheduler for your account. **With Starter access:** webhooks via a public URL (a tunnel in dev), deregistration and permission webhooks, fuzzy dedup with uploads.
- **Tests:** WireMock tests on recorded real responses, webhook idempotency (deliver twice → one activity), crash mid-job → resumes, token expiry → NEEDS_REAUTH.
- **Exit:** run with your watch → the activity appears in the app with no action from you (on the Personal tier: within one pull interval).

### Phase 3 status (20 Dec 2026)

Done: **activities from the watch, with a Garmin Personal API key** ([§4.2](04-garmin-integration.md#42-integration-module-backendmodulesgarmin)).
- **What it does:** a finished activity reaches Garmin Connect, and from there the app: when it opens, when it is pulled to refresh, and every 10 minutes on the server. Older activities follow by themselves, newest first.
- **In the app:** Home and the Garmin card on Profile say when Garmin last answered, and what is wrong if something is.
- **Instead of the planned job queue and `synchronization_history`:** one table of what came of each activity, and one of how far back the history is. For one person's account that is enough to never download twice, to retry and to resume after a restart.
- **Tests:** 16 against a stand-in that answers as Garmin's documentation says. They cover a long history, a burst of new activities, retries, 429 with Retry-After, an expired token and a refused key, activities without a file, duplicates and deletions, and disconnecting in the middle of a run. **Not yet checked against Garmin itself**: that takes the key on the server, and then the exit check with a real watch.

Built before the key, for the tiers where each person signs in at Garmin (nothing syncs through it yet):

Done: **connecting a Garmin account on the backend** ([§3.5](03-api-contracts.md#35-integrations-garmin), [data model](02-data-model.md#as-built-in-phase-3-v9__external_integrationsql)).
- **Sign-in:** OAuth 2.0 with PKCE. The server makes the sign-in address; Garmin sends the browser back to the server, which exchanges the code and sends it on to the app with the result. A sign-in works once, within 10 minutes.
- **Tokens:** AES-256-GCM at rest, with a key from the environment, each bound to its person and column. Refreshed before they expire; a refused refresh asks you to connect again. Never sent to the apps or put in an export.
- **Settings:** the client id, secret and Garmin's two URLs come from the environment. Without them, connecting answers `503 GARMIN_NOT_CONFIGURED`; with only some of them, the server doesn't start and says which are missing.
- **Tests:** 15, against a stand-in token endpoint that answers as the OAuth RFCs describe: the challenge matches the verifier sent with the code, a state can't be used twice or late, a declined or failed sign-in, refresh, a refused refresh, disconnect, and the settings. The RFC 7636 example is checked exactly. Not yet checked against Garmin itself.

Done: **the Garmin card on Profile**, on Android and iOS. It shows the connection (not set up on the server, not connected, connected since, needs connecting again, removed in Garmin Connect), opens the sign-in in the browser, and reads the result when the server sends the browser back to the app (`fitplatform://integrations/garmin?result=…`). Disconnecting asks first. Checked on the Android emulator against the stand-in: connect, a declined sign-in, disconnect.

Only with Starter access: webhooks, deregistration at Garmin, and the job queue and sync history they need.

## Phase 4: Training engine and calendar

- `shared-contracts/workout`: definition model, validator, estimator (time/distance/load), human-readable rendering.
- A **deterministic periodization engine** (goal, race date, current volume, availability, rest days → weeks with BASE/BUILD/PEAK/TAPER phases, ~3:1 load/recovery cycles, a weekly volume increase cap, long-run cap, taper of 1–3 weeks depending on distance) that produces real structured workouts from a template library. It works without AI and is the safety net under the coach.
- Plans: create (draft → review → approve), edit, pause/resume, and skip/move/replace workouts.
- Calendar screen: month/week views, rest days, completed activities, weekly planned vs actual volume, plan progression.
- Planned vs actual matching and step-level compliance (§4.5).
- **Tests:** property-based tests on the plan engine (no week exceeds the cap, taper ends on race day, rest days respected), validator, matcher, timezone/DST cases for calendar dates.
- **Exit:** generate a half-marathon plan, move and skip workouts, upload a run → it's matched with a step-by-step comparison.

### Phase 4 status (13 Dec 2026)

Started before Phase 3, which waits for a Garmin Personal key. Phase 4 needs nothing from Garmin.

Done: **the workout format** (`shared-contracts/workout`, [§3.6](03-api-contracts.md#36-training-plans-and-calendar)).
- **What it is:** structured workouts (steps, nested repeats, durations, targets) in one JSON format for the backend, both apps and, later, the Garmin converter.
- **Validator:** the same rules in the app and on the server, with an error per field. Impossible combinations and runaway repeats are rejected without expanding them.
- **Estimates:** duration, distance and load, on the same zones and scale as the load calculated for activities. Anything that would need a guess (a lap-button step, an unknown pace) is left empty with the reason.
- **Text:** a workout as one line or as rows, in metric or imperial, with swim paces per 100 m or 100 yd.
- **Tests:** 27, on the JVM here and on the iOS simulator in CI. The documented example reads and writes exactly; estimates are checked against values worked out by hand.

Done: **the plan generator** (`backend/…/training/engine`).
- **What it makes:** running plans for a 5K, 10K, half marathon or marathon on a race date, or general fitness for 4 to 24 weeks. Every day from the start to the race is a workout or a rest day, and every workout is a real structured workout in the format above, with its estimate.
- **Inputs:** current weekly running time, longest recent run, 3 to 6 runs a week, rest days, long-run day, an optional target time and an optional recent race or best effort. Bad inputs get an error per field: a race too soon for the distance says how many weeks there would be, and one too far off gives the earliest start that works.
- **Rules:** base, build and peak phases, then a taper of 1 to 3 weeks by distance. Three loading weeks to one recovery week. A week grows at most 10 % over the biggest week so far, and a long run at most 10 % over the longest of the last 30 days, within caps per distance. Hard sessions take at most half the week and never land next to each other when the week allows. No AI is involved: the same inputs always give the same plan.
- **Paces:** from a recent result, with the Daniels–Gilbert equations (VO2max, threshold and interval paces, race predictions). Without one, hard sessions use heart-rate zones and the plan says so. A target well ahead of the prediction gets a warning. *(Later replaced: you pick your paces, and nothing is predicted. See "Plan builder" below.)*
- **Tests:** 18. The pace model and a 12-week half-marathon plan are checked against values worked out by hand. Hundreds of random plans (every goal, start day, rest-day pattern, volume and fitness, from a fixed seed) are checked against every rule: weekly growth, long-run growth and cap, rest days, recovery weeks, the taper stepping down, the race on race day, valid workouts and the same plan twice.

**Plans that fit each runner (24 Dec 2026).** Six purposes besides races and the first 5K, questions before a plan is made (where you are now, your week, how hard, what is harder for you, hills, pain), and a plan that changes with you while it runs. What it rests on and what each answer does: [the design](superpowers/specs/2026-12-24-plans-that-fit-design.md).

**Rules rewritten from research (22 Dec 2026, generator version 2).** Plans already on the calendar stay as they are.
- **Each distance has its own sessions:** hills and short tempo in base, threshold and 2 to 4 minute intervals in build, then the race's pace: 3 to 5 minute repeats for 5K, 5 to 8 for 10K, and the end of every other long run for the half and the marathon. Repeats get longer week by week.
- **Long runs:** at most 10 % longer than the longest of the last 30 days ([5,200 runners](https://pmc.ncbi.nlm.nih.gov/articles/PMC12421110)), a fifth shorter in recovery weeks, and up to 90 minutes (5K), 105 (10K), 130 (half) or 3 hours and 32 km (marathon). The longest is three weeks before a marathon.
- **Mostly easy:** all fast running is at most 22 % of a week, 28 % with a race-pace long run.
- **Taper:** 1 week for 5K, 2 for 10K and half, 3 for the marathon, always stepping down ([158,117 marathon runners](https://pmc.ncbi.nlm.nih.gov/articles/PMC8506252/)). It keeps some speed ([Bosquet 2007](https://pubmed.ncbi.nlm.nih.gov/17762369/)), with a short session 3 to 5 days before the race.
- **How long:** a race day starts at the longest of three: what is usual for the distance (8, 10, 12 or 16 weeks), what your week and long run need to grow, and how far a target time is from your best effort of the last six weeks, never an older record. That last one counts five weeks a point of VO2max: Daniels raises a runner a point every four to six weeks, and [a trial](https://pubmed.ncbi.nlm.nih.gov/23752040/) saw recreational runners get 4 to 5 % faster over 10 km in ten weeks. A plan to a race can be 52 weeks; the extra ones are base.
- **What is custom, not proof:** the recovery week every fourth week, the share of each session and race-pace long runs come from [92 published marathon plans](https://pmc.ncbi.nlm.nih.gov/articles/PMC11065819/) and coaches; no trial compares whole plans.

Done: **plans and the calendar on the backend** ([§3.6](03-api-contracts.md#36-training-plans-and-calendar), [data model](02-data-model.md#as-built-in-phase-4-v4__training_planssql)).
- **Plans:** a draft from the generator, then approve, pause, resume and abandon. One plan is current at a time. Inputs you leave out come from your profile or are measured from your last 4 weeks of runs, and the plan keeps where each came from.
- **Calendar:** whole weeks of planned workouts, rest days and activities. Activities are placed on the local day they were run. Each week shows its phase, and planned (estimated) against actual (measured) running time and distance.
- **Workouts:** add your own, move or change one, skip it or take the skip back, delete it. All within the rules: today or later, inside the plan, and the race stays on race day. Each workout has a version, so two devices never overwrite each other.
- **API document:** the workout format's step, duration and target types are described as `oneOf` with a `type` discriminator, checked against real requests like every other schema.
- **Tests:** 7 API tests, against real PostgreSQL. They cover:
  - drafts from measured inputs, off the calendar until approved;
  - activities on their local day;
  - one current plan, and ended plans completing;
  - every workout change and its errors;
  - pause and resume, both kinds;
  - abandoning;
  - errors per field.
  Every new operation is also called once in the OpenAPI check.

Done: **matching runs to planned workouts, with a step-by-step comparison** ([§4.5](04-garmin-integration.md#45-planned-vs-actual-matching), [§3.6](03-api-contracts.md#36-training-plans-and-calendar)).
- **On import:** a run is matched to a planned workout of the same sport on its local day when it clearly is that workout, and otherwise left for you to decide. "Clearly" means at least 80 % of the planned time and distance, or one lap per planned step and at least half the size. When two workouts fit about as well, neither is picked.
- **Otherwise you decide:** the calendar suggests the likely run for a planned workout (same sport, a day apart at most). You match it, or decline it so it is not suggested again. You can also match any run of yours within a week of the workout, or undo a match. Deleting the run puts the workout back to planned.
- **Comparison:** each planned step against what was done. Steps are lined up in this order:
  - a one-step workout is the whole run;
  - otherwise one lap per step, which the watch makes when it runs the workout or you make by pressing lap (the watch's own km laps do not count);
  - otherwise each step is cut by its planned time or distance.
  Per step, what was done is measured: lap values, or the samples. Time on target is calculated from the samples: pace smoothed over ± 5 s, heart-rate zones from your max heart rate. Repeats are counted. Anything missing is named, not filled in: no max heart rate, too few readings, no distance, the run ended early.
- **Not yet:** the exact match by our tag in the watch's FIT file (§4.5 step 2) needs workouts published to the watch (Phase 5). Until then, matching goes by day, size and laps.
- **Tests:**
  - the comparison on recordings worked out by hand: laps, cut by time with a pause, ended early, one step, a lap after the last step, missing data;
  - the matching rules;
  - 3 API tests against real PostgreSQL, using generated FIT files: matched on import, suggested then declined, matched by hand, unmatched, every error.
  The exit check above (upload a run and it is matched step by step) passes with generated files; with your watch's files it is still to do.

Done: **the Calendar tab and plan screens** (app).
- **Calendar:** a week or a month at a time, weeks from Monday to Sunday. Each week shows the plan's phase and planned (estimated) against done (measured) running time and distance. Each day shows its workouts, runs and rest days. A workout is Planned, Done, Skipped or Missed. A done one shows how it went, and a planned one flags a run the server suggests for it. A total that is not known is shown as unknown, never as 0: without paces, planned workouts have a time but no distance.
- **Month:** a grid of the month's whole weeks. Each day marks its workouts by state (done filled, planned a ring, missed a red ring, skipped a dash) and its runs not matched to a workout (a square), with a key; screen readers hear each day spelled out. Tapping a day opens its week. Below the grid, each week with its phase and done against planned time. A month is fetched with a week either side.
- **Workout page:** the steps, and the estimate marked as an estimate, with anything missing explained. What you can do depends on its state:
  - match the suggested run or decline it, or match any run of the same sport within a week;
  - move it, skip it or plan it again, delete it;
  - unmatch a done one.
  A done workout has the step-by-step comparison: per step what was planned, what was done, time on target and whether it was done.
- **Plans:** create a draft (goal, race day or weeks, target time, start, runs a week, long-run day, rest days, and optionally your current running and a recent result). Review it: warnings, every input with where it came from, the paces worked out and how, each week. Then approve, pause, resume, stop or discard it. A list of all plans, drafts included, reachable from the calendar with or without a plan. A draft's week with fewer runs than asked for says why: the generator leaves out easy runs when a week is too short for all of them.
- **Offline:** each week fetched is kept on the device, and the two weeks either side of the one on screen are fetched with it. Weeks seen before open offline, with their workouts and any comparison already opened. Changes need a connection.
- **Not in the sync feed:** plans and workouts are read from `/calendar` instead. The server works out rest days, volumes and suggestions, and the app shows them rather than working them out a second time.
- **Sign-out:** every saved table is now emptied by one cleanup created when the app starts. Before, a table was emptied only if its screen had been opened since the app started.
- **Tests:**
  - 5 repository tests: weeks saved and read offline, changes kept in step with the saved weeks, comparisons saved and dropped, the draft request, sign-out;
  - 19 view-model and format tests;
  - a Calendar step in both UI smoke tests, week and month;
  - tried by hand on the Android emulator against the real backend: create and approve a half-marathon plan, match a run and see the comparison, unmatch, move, and a general-fitness draft.

Done: **adding and editing workouts** (app).
- **Add:** "Add a workout" under this week or a later one. Pick the day (today up to a year ahead), the sport, a name and the steps.
- **Edit:** "Edit" on a planned workout changes its name, sport, description and steps. Its day changes with Move, as before. A done, skipped or missed workout can't be edited.
- **Steps:** each step is a warm-up, active, recovery, rest, cool-down or other step. It ends after a time, a distance, the lap button or, for strength, a number of reps. Its target is none, a pace with give or take, a heart-rate zone or a heart-rate range. Steps can be grouped in a repeat (2 to 99 times), moved up and down, and removed. A line under the steps sums the workout up as it will be shown.
- **Kept exactly:** distances and paces are typed in the profile's units, but a value you don't change is sent back as it was, not rounded through miles. Steps the editor can't change yet (ends by heart rate, speed, cadence and power targets, a repeat inside a repeat) are kept as they are, and can still be moved or removed.
- **Checks:** the shared workout rules run in the app as you save, and the server's answers land on the same fields. A value that can't be read ("ten" for a time) is named as such. A workout changed on another device meanwhile is not overwritten: your edits stay, and saving again applies them to the new version.
- **Sent once:** a new workout is sent with an `Idempotency-Key`, so a retry after a lost answer does not add it twice.
- **Tests:** a repository test (saved on its day, the key sent), 5 editor tests (building, unreadable values and rule errors, server errors, imperial values kept exact, only planned workouts, a change from another device). Both UI smoke tests add a workout. Tried by hand on the Android emulator: errors shown, a repeat with a pace target added, then edited.

Phase 4's exit check with your watch's files is still to do: generate a half-marathon plan, move and skip workouts, upload a run, and see it matched step by step.

## Phase 5: Garmin workout publishing (needs Starter approval)

- Converter + capability table from Garmin's docs, the publishing state machine, publish window, reconciliation, create/update/move/delete/skip/pause.
- Per-workout sync badges in the app (Synced to Garmin / Pending / Not supported: reason / Failed: Retry).
- **Tests:** converter exhaustively against the capability table, state machine under injected timeouts and 5xx (no duplicates), recorded-response contract tests.
- **Exit:** approve a plan → workouts are on the Garmin Connect calendar → execute an interval workout on the watch → it syncs back, is matched via `wkt_step_index`, and shows a step-by-step comparison. Then move and delete workouts and confirm Garmin follows.
- **If Starter isn't approved yet:** this phase is blocked. Phase 6 can start first. I won't ship a stand-in and call it done.

Starter is for businesses, and this app is for one person, so the calendar is unlikely to come. Instead:

Done: **workout files for the watch.** `GET /scheduled-workouts/{id}/fit` and **Save for Garmin watch** on a planned workout ([04-garmin-integration.md](04-garmin-integration.md) §4.4).
- **Tests:** 5 backend tests that read each file back with Garmin's decoder (steps, repeats, every ending and target, sports, the download), and 2 app tests. Checked on the Android emulator: the file is saved under its own name.
- **Not checked:** the file on a real watch.

Done: **workouts to Garmin without a cable, through intervals.icu** (backend and app; [03-api-contracts.md](03-api-contracts.md) §3.5.1).
- Profile → intervals.icu: paste the API key once. The server sends planned workouts to intervals.icu as FIT files and keeps them in step; intervals.icu puts the next 7 days in Garmin Connect's calendar.
- **Tests:** 9 backend tests against a stand-in (sending, only changes, unsendable, 429, refused key, disconnect, account deletion) and 3 app tests. Checked on the Android emulator: a wrong key, connect, 3 workouts sent, disconnect, all 3 taken off.
- **Not checked:** intervals.icu itself and a real watch; that needs your key ([06-your-part.md](06-your-part.md), item 2d).

Next: an app on the watch that fetches the workouts itself (Connect IQ), which needs the watch's model and Garmin's SDK ([06-your-part.md](06-your-part.md), item 2b).

## Phase 6: AI coach

Design rules:

- **The LLM never computes or invents metrics.** The backend builds an **athlete snapshot** deterministically (weekly volume, consistency, pace trends, pace at HR, zones, VO2max, LT, load CTL/ATL/TSB, PRs, race results, compliance). Every field is tagged `MEASURED` (device/Garmin), `CALCULATED` (our formula, named), `USER_ENTERED` or `MISSING`. Missing data is passed as missing, and the prompt requires the model to say so, not guess.
- **Structured output only.** The model returns JSON validated against a schema: plan adjustments, workout swaps, explanations. Every proposed workout passes the shared validator **and** the plan-engine guardrails (volume cap, recovery, taper). Anything violating them is rejected and regenerated or flagged.
- The model personalizes and explains on top of the deterministic engine; it doesn't replace it. Proposals are never applied without the user's approval.
- A weekly adaptive review compares last week's compliance and fatigue signals → proposals for upcoming workouts → (on apply) Garmin republish.
- `CoachModel` port with an OpenAI adapter. Prompts are versioned, and every LLM call is logged with inputs and outputs for debugging (no secrets). Per-user rate limits and cost tracking.
- **Tests:** snapshot builder (provenance correctness), guardrail rejection, schema validation, a mocked model in CI, and a small offline evaluation set of real-history scenarios run manually.
- **Exit:** the coach builds a plan from your real history, cites its data sources, flags missing metrics, and adapts next week after a missed workout.

Done: **the athlete snapshot** (backend and app). The coach's model isn't connected yet: it needs an AI provider and key, which only you can choose and pay for.
- **`GET /coach/snapshot`:** built by fixed rules (`AthleteSnapshotBuilder`) from your profile, activities, plans and workouts. Every number is a fact tagged `MEASURED`, `CALCULATED` (with the method's name), `USER_ENTERED` or `MISSING` (with the reason, and no value). A `missing` list names each missing fact by its path.
- **What's in it:**
  - you: age, weight, height, sex;
  - heart rate: max and resting with their profile source, zones from max heart rate, and lactate threshold (missing until Garmin sync);
  - running, 8 weeks: runs, time and distance per week (measured), pace, weeks with running, runs a week, the longest run of the last 4 weeks;
  - the trend of zone-2 pace (this 4 weeks against the 4 before);
  - VO2max from a watch (Garmin's own, once a day has one), and a VO2max estimate and threshold pace (Daniels–Gilbert) from the best effort, race or entered result of the last 12 weeks, named;
  - load: fitness (42-day average), fatigue (7-day), form, and weekly load, from each activity's Edwards load; activities without a load are counted and said;
  - records; race results, measured (races on the calendar done with a run) or entered (for a plan);
  - planned workouts of the last 4 weeks: done, skipped, missed.
- **Coach tab** (taken out of the app with the "Map" look, Phase 7): shows the snapshot: each number in your units with where it came from (as a word, not only a color), its note, and what's not known, grouped by reason. Fetched each time the tab opens; not kept offline.
- **Tests:** 7 builder tests (everything missing when nothing is known, profile sources, measured weeks and what a run lacks, zone-2 pace, fitness from efforts, races and entered results, load averages and notes, compliance and results), 2 API tests against real PostgreSQL with an imported run, the OpenAPI check, 4 app tests, and a Coach step in both UI smoke tests. Tried on the Android emulator against the seeded account: the fastest 5 km of its run gives a VO2max estimate and threshold pace, and every missing fact gives its reason.
Done: **the weekly review, proposals and their rules** (backend). Everything around the model, without the model: it waits for your provider choice and key.
- **`CoachModel` port:** one adapter per provider; none is set up. Without one, `POST /coach/adaptations/run` answers `503 COACH_NOT_CONNECTED`. Tests use a scripted model that exists only in the test code.
- **The answer:** `CoachAnswer`, a summary, `citations` (snapshot paths it relies on), `unknowns` (missing paths it names), and `changes`: `MOVE`, `REPLACE`, `SKIP` or `ADD`, each with a reason. It is read strictly: an unknown or missing field is an error. The JSON Schema sent to the model is made from the class itself (`JsonSchemas`), so the two can't drift apart.
- **The rules (`ProposalGuard`):**
  - Citations must be known facts, and `unknowns` must be facts that are actually missing.
  - Changes may touch only planned workouts from today to the end of next week, never the race, each once, within the plan. Definitions must pass the shared validator, with a length that can be known.
  - No week may get worse than planned: running time grows to at most 1.10 × the last 4 measured weeks (not at all in recovery, taper and race weeks), and no run longer than the week's long run or the recent longest + 15 min.
  - At most 2 hard sessions a week (none added in base, recovery, taper or race weeks), no more back-to-back demanding days, and a rest day kept.
  - "Hard" is read from the workout itself (`WorkoutIntensity`): at least 5 minutes at threshold or faster. Unknown counts as hard.
  - The limits for this week and next are given to the model, and the same numbers are checked.
- **Review:** the versioned instructions (`coach/prompts/weekly-review-1.md`), the snapshot, the calendar from last Monday to next Sunday, and the week limits. An answer that fails is sent back once with what was wrong; if none passes, `502 COACH_UNAVAILABLE` and nothing is proposed.
- **Proposals:** a passing answer is `PENDING` (or a `NOTE` when it changes nothing); a newer review makes a waiting one `STALE`. Applying it checks that each workout is unchanged since and that the rules still hold (else `STALE`, `409`), then changes the calendar all at once. Proposals can also be dismissed and listed.
- **Call log and limits:** every call is logged (`coach_model_call`): prompt version, model, attempt, what was sent and returned, outcome, problems, tokens, cost and time. Keys are never stored, and the log is deleted with the account. Up to 5 reviews per person in 24 hours (`429` with `Retry-After`); the count is taken under a lock, before the model is asked.
- **Tests:** 8 rule tests, 3 schema and prompt tests, 5 API tests with the scripted model (apply, retry then give up, stale and dismissed, rate limit, not connected), and the OpenAPI check.
Done: **the weekly review in the app.**
- **Coach tab:** a "Weekly review" card comes first. Until a model is set up it says the coach isn't connected (`modelConnected` in `GET /coach/proposals`). Once one is, "Review my week" asks for a review. The newest proposal shows its state, summary, each change in one line with its reason ("Move “Tempo” from Wed 16 Dec to Fri 18 Dec"), the facts it is based on with their source, and what it doesn't know. "Apply changes" and "Dismiss" act on a waiting one; if it went out of date meanwhile, the reason is shown and so is the proposal as it is now.
- **Errors say what happened:** not connected, no valid answer this time, or enough reviews for today.
- **Tests:** 3 app tests (change lines and states, cited facts named and shown as what they are, review then apply then a stale dismiss), and a review step in both UI smoke tests: the UI test server's scripted coach answers with a note. Tried on the Android emulator.
Done: **the Monday-morning review.**
- **When:** every hour, the server looks for whom it is Monday, from 6:00 in their own time zone (`fitplatform.coach.weekly-review-hour`). Everyone with an active plan gets a review, as if they had asked; its proposal waits on the Coach tab. Nothing runs while no model is set up.
- **Once a week:** each person's week is claimed first (`coach_weekly_review`), so servers running side by side never review someone twice. Someone who already asked for a review that day isn't asked again. A review the model couldn't give is given back and tried the next hour; the daily limit on reviews bounds how often.
- **Tests:** 3 (when it is due, everyone with an active plan reviewed once and not those who asked or have no plan, a failed review tried again). Tests and the UI test server turn the schedule off (`fitplatform.coach.weekly-review: false`) and run it with the time they need.
- **Waiting for you:** an AI provider and key. Its adapter is then one class, plus a small offline set of real-history scenarios to try it on.

## Phase 7: Polish and release

- Analytics screens complete (volume, trends, VO2max, predictions, consistency, load). Home dashboard.

Done: **Home shows today and this week** (app).
- **Today:** today's workouts, each as on the calendar (tap to open), and runs not matched to one. With none: "No plan yet" with a way to Calendar, "Rest day", or "Nothing planned today"; and the next workout this week.
- **This week:** planned (estimate) against running done, as on the calendar.
- The saved copy shows at once and opens offline, then the server's; offline, Home says so. The Devices card follows Garmin's connection, links to Profile once the server has Garmin set up, and says .FIT files can be imported meanwhile.
- **Tests:** 1 app test (saved copy, offline, then the server's), and a Home step in both UI smoke tests. Tried on the Android emulator.

Done: **the Progress tab** (backend and app).
- **`GET /progress?weeks=12|26|52`** (`ProgressBuilder`): by the same rules and methods as the athlete snapshot.
  - Each week: runs, time and distance (measured), pace (time over distance), runs left out for lacking a value, and the week's load from every sport.
  - Consistency: weeks with running of the full weeks, the current streak and the longest.
  - Daily fitness (42 days), fatigue (7 days) and form, warmed up on the 90 days before, so the first week doesn't start from zero.
  - The VO2max estimate week by week (Daniels–Gilbert, best effort, race or entered result of the 12 weeks before), and all-time records. (Race predictions were dropped later: only Garmin's own times, as you copy them, are shown.)
  - What can't be known is empty, and `notes` say why.
- **App:** 12 weeks, 6 months or 1 year.
  - A bar chart of weekly time or distance; tap or drag to pick a week, which is then described under the chart. This week, not over, is outlined.
  - Consistency tiles; fitness and fatigue as two lines (one dashed, with a legend); the VO2max estimate with its trend; predictions with time and pace; records (tap to open the run).
  - Every calculated value says so and how.
- **Charts** (`FitBarChart`, `FitLineChart` in the design system): thin marks, rounded bar tops on a zero baseline, recessive grid, round axis ticks, 8 dp markers ringed with the surface, each bar a screen-reader element. Two series colors per mode, checked with a palette validator (lightness, chroma, color-vision separation, contrast) against the card surface.
- **Tests:** 5 builder tests, 1 API test, the OpenAPI check, 2 chart, 2 format and 1 view-model tests, and a Progress step in both UI smoke tests. Tried on the Android emulator.

Done: **data export and account deletion** (backend and app; both app stores require deletion in the app).
- **`GET /me/export`:** a ZIP streamed from the server: a README, `account.json` (account, profile, records, plans, workouts, the coach's proposals and every request to its model), and for each activity its detail with every sample plus the file you imported.
- **`POST /me/delete`:** asks for the password again, locks the account row (so an import in flight finishes first, or fails and removes its own file), deletes it with everything that cascades from it, then the stored files.
- **App, Profile → Your data:** Export downloads to a temporary file, then the system "save as" (Android: Storage Access Framework; iOS: the Files export sheet) puts it where you choose; no storage permission. Delete account asks for your password in a dialog that says what goes; on success the app signs out and clears its offline copy.
- **Not built yet:** deregistering from Garmin on deletion, which waits for the Garmin connection (Phase 3).
- **Tests:** 2 API tests (the ZIP's contents and original file; wrong password, files gone, tokens dead, other users untouched, the address reusable), the OpenAPI check (now with file responses), 3 data tests, 2 view-model tests, and both UI smoke tests now register a throwaway account and delete it. Tried on the Android emulator, saving to Downloads.

Done: **accessibility checks on Android** (app).
- The Android smoke test checks every screen it waits for with Google's Accessibility Test Framework (`AccessibilityAudit`): touch target sizes, labels, contrast. It reads what a screen reader gets, Compose's elements included (the view-based hook Compose's test rule offers sees none of them), with a screenshot for contrast. An error fails the test and names the element; warnings go to the log (tag `A11y`).
- Fixed what it found:
  - the screen edge cut the full-screen map's MapLibre logo (a link) to a 43 dp tap area;
  - the Progress chart's bars were tappable for screen readers at 24 dp wide, and are now only read (each already says what picking it shows);
  - on a 320 dp phone (CI's emulator) a day of the month calendar is 36 dp wide: a week row is now the tap target (a tap on any day opened its week anyway), read as its days;
  - also at 320 dp, or with large text, tab labels lost their ends ("Calenda"): all six now shrink together to fit.
- Left as warnings, each looked at on screen: contrast estimates the screen doesn't bear out (text fields' outlines taken for their text), MapLibre's logo (logos are exempt), and an "Other" chip in two groups of the workout editor (each group is introduced by its label).
- Test tags are resource ids on Android now, so the checks, UI Automator and Play's pre-launch report can name elements.
- **iOS:** Apple's audit (`performAccessibilityAudit`) runs on 14 distinct screens of the iOS smoke test. Each finding goes to the job log (lines starting `A11Y`) and fails the test unless it is one of two kinds, looked at and let be (`isAccepted` in `SmokeUITests`). It adds about 2 minutes to the test (222 s → 351 s). Its findings vary a little from run to run, and Apple often names no element:
  - Material's pull-to-refresh indicator was exposed while hidden above the list. Fixed: `FitPullToRefreshBox` hides it until it is pulled.
  - A hit area too small on a run's page and on Calendar's week. Apple doesn't name the element. On Calendar it is likely the same indicator; on a run's page, possibly a native MapLibre control.
  - "Potentially inaccessible text", which names no element: Apple's guess from the pixels. It comes and goes between runs and screens (Progress, sometimes a workout's page). On Progress it is the chart's axis labels, which are drawn. Accepted: each bar is read with its value and week.
  - The account's email address on Profile taken for an unreadable label. Accepted: a false positive.
  - The two small hit areas, on a run's page and on Calendar's week, didn't show in four runs after the pull-to-refresh fix. Then one did, on a run's page: the same indicator, while the page refreshes on opening. The indicator is now always left out of accessibility.
  - An audit the simulator can't finish in time ("Audit failed to complete in time", once in four runs) is tried once more, then skipped with a log line.
- **Not done:** a pass by hand with TalkBack and VoiceOver.
- **Test:** the check fails on a planted unlabeled 16 dp button, and passes on the app at 412 dp and 320 dp wide.

Done: **languages, the groundwork** (app). The app's text can come from `strings.xml` files, one per language, on Android and iOS; see [01-architecture.md](01-architecture.md) §1.6.
- **Moved:** every screen (the tab bar, sign-in and register, Home, Activities, Progress, Calendar, Coach and Profile), and the format objects' numbers, units, dates and names, in `formats.xml`. Text the server writes, and workouts' steps as text, stay English.
- **No second language yet.** A translation needs a translator.
- **Test:**
  - a throwaway German file switched those screens on a German emulator, English filling the gaps, with the tests' tags unchanged;
  - `TranslationsTest` catches a translation with an unknown name or changed placeholders.

Done: **tablets** (app). Beside the navigation rail, from 600 dp, every screen is a column of at most 720 dp.
- **Activities side by side.** With room for both (840 dp windows and up), the list and the chosen activity sit side by side; the chosen card is outlined, and screen readers hear it as selected. If the window narrows, the chosen activity moves to its own page.
- **Crossing 600 dp keeps screen state.** Rotation, split screen or a foldable opening no longer drop what screens remember: the rail and the bottom bar now share one layout.
- **Navigation bar.** Beside the rail, pages stay clear of the system navigation bar, so a list's last item can scroll out from under a 3-button bar.
- **Month calendar.** Its Weeks rows are at least 48 dp tall. A one-line week was 36 dp, a target too small to tap reliably. Phones never had those rows on screen during the check; tablets do.
- **Test:** the Android smoke test, with its accessibility check, passes at 1280×800 dp as well as phone sizes, going through the side-by-side view. It doesn't run at tablet size in CI.

Done: **performance** (backend and app).
- **Database:** every foreign key has an index (`V8__foreign_key_indexes.sql`), so deleting an activity, a plan or a proposal no longer scans the tables that point to it. `SchemaIndexTest` fails if a foreign key lacks one.
- **Android release:** R8 with resource shrinking. The APK went from 67 MB to 48 MB.
- **Cold start on the emulator:**

  | Build | Cold start |
  |---|---|
  | Debug | 2.7 s |
  | Release, as installed | 1.35 s |
  | Release, profile-compiled | 0.63 s |

- **CI** builds the release APK, so shrinking problems show up in the pull request.
- **Baseline profile.** The release APK carries one (`mobile/androidApp/src/release/generated/baselineProfiles/`), so a fresh install has the code it needs compiled ahead of time. `:mobile:baselineprofile` makes it: against `:backend:uiTestServer`, it signs in and goes through every tab, a run's page and its splits. It is rerun by hand (`generateBaselineProfile`, about 20 minutes on an emulator) and committed. A separate startup profile lays out the code needed at launch first in the APK.
- **Measured on the emulator, the profile's gain can't be told from noise.** `StartupBenchmark` times 10 cold starts to the first frame with no compiled code, then with the profile. Medians from two runs:

  | Run | No compiled code | With the profile |
  |---|---|---|
  | 1 | 1.31 s | 1.46 s |
  | 2 | 1.44 s | 1.33 s |

  An emulator doesn't run ART like a phone, and the benchmark library reports its numbers as unreliable there. A real phone settles it ([06-your-part.md](06-your-part.md), checks).
- **Not needed:** a server-side cache for downsampled streams. The app keeps each activity's streams on the device after the first load. Long lists are already lazy.

Done: **silent pushes** (backend and apps; off until the keys exist: [06-your-part.md](06-your-part.md), item 8).
- **`PUT /me/push-devices`** keeps a phone's push address (`V10__push_device.sql`); signing out with it (`pushToken` in `POST /auth/logout`) drops it. An address moves to whoever registered it last.
- **After an activity is imported or deleted**, each of the person's phones gets a push that says only "refresh": Android through Firebase Cloud Messaging (HTTP v1, signed in as a service account), iOS through APNs (a background notification, with a token signed by the `.p8` key). Changes within 30 seconds make one push, and at most one per 20 minutes.
- **Addresses Firebase or Apple call gone are deleted**, as are ones not seen for 60 days. The export lists the phones, without their addresses.
- **Tests:** 7 API tests against stand-ins for Google and Apple that check the signatures, headers and payloads: delivery, gone addresses, pacing, ownership, validation, the export, and a server without keys. Plus the OpenAPI check.
- **Apps:** each registers its push address while someone is signed in: on start, on signing in, and when the address changes; registering on each start keeps it from going stale. A push runs the same sync as opening the app, and nothing shows. Android gets the address from Firebase, set up from `google-services.json` at build time rather than with Google's Gradle plugin; without that file the app has no pushes. The notification permission Firebase's library asks for is removed: the app never shows one. iOS asks Apple at launch, as a background notification needs no permission; the app now starts its services before any screen, as a push can wake it without one.
- **App tests:** 2 data tests: registering while signed in, again after signing back in, the address sent on signing out; a push syncs only while signed in, and only for its own kind.
- **Not checked:** delivery to a real phone, which needs the keys ([06-your-part.md](06-your-part.md), checks). The iOS code builds only in CI.

Done: **Garmin attribution**, checked against Garmin's API Brand Guidelines (version 6.30.2025):
- Each activity names its device ("Garmin FR965") in the list, on its page, and on Home and Calendar.
- Progress, the coach's page and a week's totals say "Insights derived in part from Garmin device-sourced data." when Garmin data went into them. The coach's model is told too.
- The export carries `attribution` on each Garmin activity.
- The rules and where each is followed: [04-garmin-integration.md](04-garmin-integration.md) §4.7. Left for approval: the Garmin Connect tile on the connect card, and Garmin's product names ("Forerunner 965") once its API gives them.

Done: **the iPhone app with a free Apple ID**, from a friend's Mac ([06-your-part.md](06-your-part.md), item 3a).
- `mobile/iosApp/install-on-iphone.sh` prepares the Xcode project with your server's address, and says what to click. Java, XcodeGen and the Kotlin compiler go into the project's folder, checked against their checksums, and nothing is installed on the Mac.
- `mobile/iosApp/personal.yml` is the app without the push entitlement, which free accounts can't sign, and with its own app ID.
- **Checked:** the workflow `iphone-free-apple-id.yml` runs the script on a Mac without an Android SDK or Java set up, then builds the app for a real iPhone, unsigned. It runs when something that build depends on changes.
- **Not checked:** signing it with an Apple ID and installing it on an iPhone.

Done: **the plan that adapts, plan history, and the best time to run**.
- **Suggestions, never changes:** after a rough night an easier today, a missed session moved or let go, other paces after three sessions off the same way. "Take a break" for sick or away days.
- **Plan history** (Settings, and "Your plans"): finished and stopped plans, each to look at or delete. The runs stay.
- **Plan without a plan** is a page for starting one: pick the race and the hill grows with it. A stopped plan's workouts leave the calendar and are no longer matched to runs; its history keeps them.
- **Best time to run** (a line under today's run on Plan and Town, and the morning reminder): the best of the hours left today, from the forecast, daylight and the hour you usually run. The weights are the app's own.

Done: **"Town at dusk"** (app), the design of today: [the plan](superpowers/specs/2026-12-24-town-at-dusk-design.md). Its pages are under step 9.
- **Pieces that come back:** the street sign, a lamp for a day, a window for a kilometre, the stone for a distance. Signs and large numbers are in Barlow Semi Condensed (SIL Open Font License).
- **Others' colours** are the lighter blue, pink and yellow of the signs.

Done: **the "Dusk" look** (app). It took the place of the "Map" look below.
- **The top of every page is the sky of right now:** sun, moon (its real phase), stars, clouds, rain and snow, over hills that are the page's own numbers. On a run they are its climbs, on a workout its steps, on Plan the week, on a plan its weeks, on Progress VO2max in Garmin's level colours. A run keeps the sky of the hour it was run.
- **Sunrise, sunset and the moon** are worked out on the phone. **Rain, clouds and the temperature** come from the server's own forecast, asked with a rough place (a tenth of a degree). Rain under 0.2 mm an hour is shown as clouds. Without internet the sky still follows the hour.
- **Cheap to draw:** shapes are made once, and only drawing happens again, about 30 times a second; nothing when scrolled away, in the background, or with animations off. "Living sky" in Settings stops it.
- **The lettering** is Outfit (SIL Open Font License), rounder than the Instrument Sans before it.

Done: **the "Map" look** (app, version 0.3.0). Every screen was drawn again.
- **The look:** dark only; black, white and grey, big numbers, Instrument Sans. Three colours, each with one meaning (`FitTone`): orange for running and today, violet for sleep and the heart, green for what is done and the day's energy. A run's route on a dark street map is the top of Today, a run's page and Progress, with the page as a rounded panel under it.
- **Four tabs:** Today, Activities, Plan and Progress. The profile opens from the round button with your initials.
- **Picked, not typed:** pace, distance, time, heart rate, dates, days and sport are chosen on wheels, tiles and a calendar. Only names are typed. A new workout starts from a kind (easy, long, intervals, tempo) with paces from your own runs.
- **VO2max:** Garmin's own figure where it has one, otherwise the app's estimate, and the page says which. Holding the number shows its decimals.
- **The coach is out of the app.** Its server part stays, switched off.
- **Map pictures** (`RoutePicture`) are drawn once by MapLibre and kept on the phone, so lists and Today don't each run a live map. Without a connection, the route shows without streets.
- **Tests:** the app tests, and both UI smoke tests rewritten for the new screens. The Android one also passes its accessibility checks on 320 and 360 dp wide screens; small screens with large text, and every page offline, were looked at on the emulator.

Done: **records from outdoor runs only** (backend and app). On a treadmill, or with the GPS off, the watch guesses the distance. Those runs stay, but hold no record, get no rank, and don't count towards the VO2max estimate, the predictions or a plan's paces. Garmin's Personal API has neither its race predictions nor its records ([04-garmin-integration.md](04-garmin-integration.md)), so the page says the predictions are the app's own.

Done: **the iPhone app from this Windows PC** ([06-your-part.md](06-your-part.md), item 3c). CI keeps the unsigned app it builds, `iphone-from-windows.ps1` puts the server's address in, and Sideloadly signs and installs it. **Checked:** the script, in CI, on the app the Mac built. **Not checked:** signing and a real iPhone.

Done: **smoother scrolling and charts** (app). Nothing looks different: eight screens, pictured with the old and the new version, are the same but for shades the eye can't see.
- **Charts:** a line is drawn once; only the marker and its value follow the finger. Before, every chart, the map and their words were drawn again for each step.
- **A run's page** works out its charts and route off the drawing thread, so opening a long run doesn't hold up the screen.
- **Lists:** rows that look alike share what they are built from. Drawing a new map picture waits until the page rests, because MapLibre works partly on the thread that scrolls. Maps are kept as ready pictures while one page gives way to another.
- **Stability:** the domain and API types are declared unchanging to the Compose compiler (`mobile/compose-stability.conf`), so it can skip what got the same data.
- **Measured on the emulator**, release build, the same steps with 438 activities, the old and new version in turn, two rounds each:

  | | Before | Now |
  |---|---|---|
  | Scrolling Activities, the app's work for about 360 frames | 1.06 and 1.04 s | 0.86 and 0.73 s |
  | Sliding on a chart, a typical frame, start to finish | 30 and 29 ms | 17 and 20 ms |
  | Changing tabs, a slow frame (one in ten is slower), start to finish | 146 and 169 ms | 38 and 32 ms |

  Opening a run and scrolling Progress changed less than the rounds differ. The emulator draws in software, so these compare versions; they don't say how fast a phone is.
- **Both startup profiles are recorded again** with this code, now also sliding on a chart.

Done: **everything opens offline, Garmin's own race times, plainer words** (backend and app).
- **Offline:** Progress is saved on the phone for 12 weeks, 6 months and 1 year, and the newest 20 activities are fetched in full without opening them (`OfflineCopies`: when the app opens, and after a push).
- **"If you raced today" shows Garmin's predicted times** for 5 km, 10 km, half and marathon, copied from the watch on a wheel. The app's own estimate is no longer shown there.
- **Watches have their names:** "Garmin Forerunner 265S" instead of "Garmin FR265_SMALL".
- **Text:** Today says the run, the week and what is next, and nothing twice. Notes on all pages are one short sentence.
- **Checked:** on the emulator with the network off (Today, Progress, 1 year, a run never opened by hand), and the Android UI smoke test.

Done: **sleep, HRV, Body Battery, weight and heart rate zones from Garmin** (backend and app; [04-garmin-integration.md](04-garmin-integration.md)).
- **Today** shows last night: sleep and its score, HRV and its status, Body Battery.
- **Progress** has Recovery: last night, and sleep, HRV, resting heart rate or weight week by week.
- **Profile:** weight, max and resting heart rate follow Garmin's.
- **Steps and stress** (later the same day): Progress splits into Recovery (sleep, HRV, stress) and Body (steps, resting heart rate, weight). On a day with a workout planned, Today says "Take it easy today" when HRV is low, the night was under 6 hours, or Body Battery stayed under 40: a fixed rule, one line.
- **Morning reminder** (Profile, off at first): on days with a workout planned, a notification at the time picked (07:00 unless changed) says what it is. Worked out on the phone from the calendar it saved, for the week ahead, each time the calendar is read; Android sets the alarms again after a restart. Local notifications only: no server, no push.
- **Shoes** (Profile): add a pair with what it has already run, and new runs get the default pair from that day on. Each run's shoe can be changed on the run, and retired pairs stay with their runs. Garmin's Personal API has no gear (checked again 22 December 2026) and its activity files don't name it, so this is kept in FitPlatform only.
- **Garmin's own numbers** (later still): each run's training effect, as Garmin rates it (its main benefit, such as Tempo, and aerobic and anaerobic from 0.0 to 5.0); fitness age beside VO₂max on Progress; and this week's intensity minutes against Garmin's goal in Body, counted from the first day of Garmin's week, with the weeks before on the chart. Nothing is worked out here: these are Garmin's numbers, and a run Garmin didn't rate shows none.
- **Share a run as a picture** (a run's page, the button by the date): the map with the route, the day and name, the distance large, then time, pace and heart rate, and the watch's name as Garmin asks. It is shown as it will be sent, with one Share button that hands it to the phone's share sheet as a PNG (Android: the system's chooser, through a FileProvider in the app's cache; iPhone: the share sheet, which can also save it to Photos). The map's credit stays on it. Nothing leaves the phone until you pick where it goes.
- **Your year** (Progress): every run of the year on one map, around where most of them start; the map opens full screen with all of them, anywhere. Below it the year's distance, time, climb, days you ran, month by month, and the longest run. Pick one of the last three years with runs, or All (year by year since the first). It is added up on the phone from the runs it keeps, so it works offline: a run counts in the year and month it started in, by the clock where it was run; time is time moving, else the whole time; treadmill and indoor runs count, but have no line on the map.
- **Home screen widget** (Android): today's workout, or the run done, a rest day and what's next, then the week's running against its plan, with an orange bar when a distance is planned. The same words as Today, from the calendar saved on the phone, so it works offline. Drawn again when the app reads the calendar, on sign-out and just after midnight; tapping it opens the app. **iPhone:** not built. A widget reads the app's data through an App Group, and Sideloadly drops that entitlement when it signs with a free Apple ID, so the widget would install but never see anything. The words are in shared code (`TodayWidget`), ready if the app is ever signed another way.
- **Workouts:** heart rate zones are the watch's own, in its file, in intervals.icu and in the comparison after a run.
- **Checked:** backend tests against a Garmin stand-in (the year back a month at a time, then only the newest days; weight typed in the app kept; Garmin down doesn't hold up the activities), app tests, and on the emulator with sample days. **Not checked:** against Garmin itself; the sleep score's name in Garmin's answer is assumed (`overall`), and the log says the names it finds if it isn't.
- **Today as cards:** what is on today, the last run small (its route on a tile), last night, then the week with what comes next. A thin band of streets on top instead of a map over half the screen.
- **Plan builder:** a new plan is five short questions, one at a time, with a bar of steps on top: what for, when, your week, paces or heart rate, and where you are now, which ends with the whole plan in three rows, each leading back to its question. Steps slide in and out.
  - **You pick your paces:** easy, tempo and intervals, on wheels. Or none: the watch then guides by heart-rate zone. The records list ("set my paces from") is gone.
  - **Nothing is predicted:** no race times from the app anywhere (Progress, the target time, the workout editor, plan warnings). A target time starts at Garmin's own time where you copied it.
- **Matching:** a run of the right size on a day with strides, intervals or a progression is matched to it only when its laps follow the steps; otherwise the app asks.
- **Account page:** export (asks first), sign out and delete, apart from Profile.
- **Notifications** (Profile, each off at first and asking the phone first), all made on the phone: no Firebase, no paid Apple account.
  - **Run days:** the morning reminder above.
  - **After a run:** when a new run comes in, a note with its distance, time and pace. Its title says what is true from the runs saved on the phone: a new hundred km (or miles) this year, the year's longest run, the planned workout done, or else the run's name. Nothing for runs already seen in the app, for old runs that arrive late, or for other sports.
  - **Monday recap:** at 09:00 on Monday, last week's distance, runs, time and weeks in a row. Nothing after a week without a run.
  - **Your rival:** when they get ahead of you this week, once each time, between 7:00 and 22:00 and not when the app already showed it. Also switched on beside the week against them on Friends.
  - **The check in the background:** pulls new runs and this fortnight's calendar, sets the reminders again, redraws the widget and tells about a new run, or that your rival got ahead. Android runs it about every quarter hour with a connection (WorkManager); iOS when it allows (background refresh, which free Apple IDs have too). A push, where Firebase is set up, runs the check at once: after a run of yours or of your rival, and when someone asks to follow you.
- **Motion:** one quick curve, nothing that bounces or glows ([Motion.kt](../mobile/designsystem/src/commonMain/kotlin/io/fitplatform/designsystem/Motion.kt)).
  - As a page comes up its cards rise into place one after another; then bars grow, line charts are drawn from the left, a run's route draws itself from start to finish, the days of the week grow in and large numbers roll up figure by figure (and roll again where they change).
  - Only as the page first comes up: what is scrolled to, or found again on coming back to a tab, is just there. The picture to share never moves, so it is never sent half drawn.
  - Tappable cards sink a touch under the finger. On Android "Remove animations" turns all of it off.
- **Trophies:** 37 badges earned with your own runs, worked out on the phone from the runs it has ([Trophies.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/trophies/Trophies.kt)).
  - Distances from 5K to the marathon, two hours, 500 m of climb in one run and Everest's height in all; the time of day; days of the year (New Year, Valentine, midsummer, Halloween, Christmas, a Friday the 13th); habits (a weekend, two runs in a day, 7 days, 12 and 52 weeks, every month of a year, a comeback after a month off, five places 25 km apart); and totals (10, 100 and 500 runs, 100 and 200 km a month, 1000 a year, 5000 in all; miles for those who use them).
  - Five for your town: 5 km of new streets in one run, 50 whole streets, and 10, 50 and 95% of its streets. They follow the town where most of your runs start.
  - Only runs count, and only what the run recorded: no guessing. Distances allow 0.5% for GPS, so a 10K that the watch makes 9.96 km still counts.
  - Each badge is a small picture drawn by the app ([TrophyArt.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/trophies/TrophyArt.kt)): in colour once earned, grey with an orange edge for how far along before. A tap opens it large, with what earns it, the date and the run.
  - A trophy earned since the page was last open shows as a card on Home, and the note after a run names it ("Trophy: Half marathon"). What is seen is kept on the phone, and forgotten on signing out.
- **Race day:** a plan with a race has a page for it, opened from the plan, and from Home in its last two weeks ([RaceScreen.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/calendar/RaceScreen.kt)).
  - Days to go, on the way up a hill as far as the plan has come, under the sky of the race's own morning: dark as the plan starts, the sun up on the day.
  - The day's forecast from about two weeks before, for around where the last run started (a tenth of a degree). The race may be elsewhere, and the page says so.
  - The clock at every km or mile for the target you set, even or with a faster finish (2% slower at the start to 2% faster at the end). It spreads your target; it predicts nothing.
- **Units:** metric or imperial for everything, weight (lb) and height (ft and in) too. The server keeps kilograms and centimetres.
- **Licences:** a page in Settings credits the data, the typeface and the libraries, with links.
- **Same route:** a run's page shows every run that went the same way, fastest first, and how this one went against last time ("28 s slower than last time"); another run opens on tap ([SameRoute.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/activities/SameRoute.kt)).
  - The same way means much the same recorded distance (within 4%) and routes that stay close from start to finish, in the same direction. Worked out on the phone from each run's simplified line; runs without GPS never match.
  - Times are the recorded ones the app shows, never adjusted. The note after a run says "Your best on this route" once three or more runs went that way.

Done: **Home, Settings, Profile and My account** (backend and app).
- **Home** (was Today): today's workout or run on top, only when there is one, then a card each for sleep, HRV, Body Battery, resting heart rate, stress, steps, intensity minutes and VO2max; a tap shows its weeks. Garmin's Personal API has no training readiness or training status, so neither is shown.
- **Tabs:** five then, four now (see **Four tabs** below). **Me** opens from your picture on You; the icon on its top right opens **Settings**: your account, Garmin, intervals.icu, importing files (moved from Activities), notifications and units.
- **Me:** changes wait for Save. Heart rates that come from Garmin can't be changed. Your picture is from the gallery or camera, placed in its circle by dragging and pinching. The app crops it and sends a 640 px JPEG without the photo's place or date; it is kept on the phone for offline. Body, heart rate, rest days and shoes are here too.
- **Your Garmin key in the app:** Settings → Garmin Connect takes a new key when the old one ends. The server tries it before the one in its own settings.
- **Time of day** (Settings): 12 or 24 hours, as the phone has it until one is picked ([Hours.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/Hours.kt)).
- **Plus** has a button on Home and a card in Me and Settings. **Plan history** shows in Settings once there is a past plan.
- **Feed:** your own say "(Me)" and the points the run brought (without challenges), and those of the last day how long ago they were.
- **The top of Progress:** points, then distance; VO2max only where a watch measured it.
- **My account:** email, phone number (optional, only shown back to you) and changing the password, which signs the other devices out.
- **A workout with one step** shows a running track with its target instead of one solid block.
- **Feed** (a tab; only yours: You → Your runs): a card for each run with its photos, its map and where it was, your words, the numbers and any trophy it earned. On top, this month: how far, how many runs, and the days with a run as dots along the hills. The filter by sport is an icon, there only with more than one sport.
  - The pencil on a run's page changes its title, adds a note and up to six photos, from the gallery or camera. A photo is sent as a JPEG of at most 1280 px without its place or date, kept on your own server and on the phone for offline, and is in the export.
- **Notifications with humour:** Plain, Funny or Roast, picked under Notifications. The lines are written in [jokes.xml](../mobile/shared/src/commonMain/composeResources/values/jokes.xml) and fit what is true: a short run, a long one, early, late, a treadmill. "If you skip" nudges in the evening when the day's workout isn't done, and after 4, 8 and 15 days without a run.
- **Run to a city** (You): each km you run moves you along a real road from the town where you run to a city you pick. Each town on the way gives a postcard with the run that got there; arriving asks for the next city.
  - The road comes from [OSRM](https://project-osrm.org/) once per journey, asked only for the two towns' centres, never where you ran. `ROADS_BASE_URL` points to another OSRM server. Cities are GeoNames' list (CC BY 4.0), shipped with the server.
  - How far you are is worked out on the phone from your saved runs, so it works offline.
- **A letter to race day:** written on the race's page, closed until that morning.
- **A run as a video** (the play button on its map, or Share → Video): 15 seconds, the route drawn as fast as it was run with distance, time, pace and heart rate from the recording, ending on the totals. Made on the phone (MediaCodec, AVAssetWriter), 720 × 1280, no sound.
- **The top of Progress:** points, distance or VO₂max as the mountain, changed by a swipe. VO₂max comes first where a watch measures it. Distance holds this month against the last one up to the same day.
- **Easy pace** (Progress): the pace of your easy runs month by month over a year, all at the heart rate that is your zone 2 now, so the months compare. A month with under 20 minutes of it has no point.
- **Strength days:** none, one or two a week beside the runs, picked with a new plan or on the plan's page. `StrengthPlanner` keeps them off rest days, two days apart and, where it can, away from the day before a hard or long run; once a week from the peak on, none in the last week before the race. Two sessions in turn, with sets and repetitions but no weights. They don't count as running.
- **Race week:** from seven days before, the race's page goes day by day: the run or rest, and one thing to see to. Plan's race card says today's.
- **Your year as a video** (Progress → Your year): 15 seconds, every run drawn on one map as its day comes, months growing below, then time, days, longest run, best month and trophies.
- **Race your old self** (a run's page, under Same route): two recordings of one route start together, stops left out. The gap is the difference in time at the same place; below, where it was won and lost.
- **Friends on this way** (a run's page): where a friend you may race ran at least 1 km of the same way, both set off at once as two dots ([Replays.kt](../backend/src/main/kotlin/io/fitplatform/backend/friends/Replays.kt)). Only the shared stretch, never near where theirs started or ended.
- **Gym log** (Me → Gym, there once you have a strength session, and on each strength session): what you lifted, on wheels. It starts from the sets and repetitions in the watch's file, with the exercise where the watch knew it; weights are yours to add, and the wheels start at the last time's. Each lift has a line of its best set per session. Saved per activity (`gym_session`), so it goes with it when that is deleted.
- **Your town** (Progress → Your town, and on each run that went somewhere new): how much of your town's streets you ran, on its map, what is left, and the new streets of each run.
  - A street counts where a run went along it: within 18 m, in its direction, so crossing it doesn't count. One with a name is done at three quarters of its length. `CALCULATED`.
  - The town is the one nearest to where most of your runs start; it reaches 1.5 to 5 km from its centre, by its size. Its streets come from [OpenStreetMap](https://www.openstreetmap.org/copyright) through an Overpass server, asked once a town, when you open the page, and only with the town's centre. `STREETS_BASE_URL` points to another one.
  - **Find a new route** draws a loop of the length you pick through streets you haven't run, from where your runs usually start. It knows the map, not the traffic. The app hands it to Garmin Connect as a GPX file; from there it goes to the watch.
  - **Yours:** a street is yours for 30 days after your last run on it, and brighter once you ran it on 3 days in that time. The Territory page lists what goes within a week. Worked out from the runs each time, never stored.
  - **Others in town:** off until you tap Play against others. A street then belongs to who ran it on the most days of the last 30; on a tie, to who was there last. Only runs count, and none faster than 6.7 m/s on average. Others see your name and the streets you hold, never those within 400 m of a point near each start and end; that point is 100 to 250 m off, so the middle of the gap isn't your door. The page lists streets held by others with the runs it takes to get each, tapping a runner shows only theirs, and a note can say when one of yours is taken.
- **Territory** (a tap on the town, and the note about lost streets): the town on a map in hexagons of 350 m a side ([TownAreas.kt](../backend/src/main/kotlin/io/fitplatform/backend/streets/TownAreas.kt), [TerritoryScreen.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/streets/TerritoryScreen.kt)).
  - The page leads with who has how much of the town and up to three next moves: yours at risk, then the areas closest to be won.
  - An area belongs to whoever holds the most metres of streets in it, at least 200. You are orange; the first three others to join have a colour each, the rest are grey.
  - A tap on an area lists its streets: whose they are, the runs it takes, the days left, and who is one run away. "Take it" draws a loop through it.
  - **News:** when someone's run takes areas from you, the feed says who took which, with a button to win it back; your own run's card says what it won. Worked out from the runs in their order each time, never stored.
  - Yours that could be lost, within three days or to someone one run away, fade in and out.
- **Recording a run with the phone** (from Town and Plan): run, walk or ride, with distance, time, pace and the way on a map, also with the screen off. No height: the phone doesn't measure it well enough.
  - Its map opens at once: roughly where the phone is (its memory, Wi-Fi or masts), or your town, until the GPS is exact. The rough place is never counted. While running it shows the areas of the territory and whose the one you are in is.
  - What stays the same from run to run (voice, auto-pause, strap, live, safety link) is behind Options.
  - **Every kilometre or mile** it buzzes and shouts (Hype), says distance and time (Voice), only buzzes, or stays quiet; every fifth on a ride. The voice is the phone's own.
  - **A planned workout** can be followed: today's is picked by itself. Each step shows what is left and whether to go faster or slower, and is told by voice. The steps become the laps, so the run is compared with its plan like a watch's.
  - **Heart rate** comes from any Bluetooth strap that uses the standard heart rate service. It goes into the run and holds heart rate targets.
  - **Along a new route:** "Run it now" on the new route's page draws the route in white, and the phone says each turn about 50 m before and again at it, when you leave the route and when you are back ([Way.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/record/Way.kt)). A bend that isn't sharp isn't called a turn.
  - Each position is kept on the phone as it comes, so a recording broken off comes back paused. Positions rougher than 25 m and jumps are left out, and so is the way made during a pause.
  - Once finished, a summary shows its points, new streets and the areas it won; a run from a watch is greeted with the same.
  - The app writes a FIT file and imports it like a watch's, so feed, town, trophies and plan treat it the same. Without a connection it waits on the phone (`recording` in the app's database) and goes later.
  - When the watch recorded the same run, the watch's is kept, unless the phone's has a note or photos.
  - Android needs the location permission and shows a notification while recording; iPhone needs location while using the app. Location is asked for only on that page.
- **Rank** (Progress, Me): Bronze to Diamond in three divisions each, then Legend ([Rank.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/rank/Rank.kt)). The points are counted by the same code on the phone and the server ([Points.kt](../shared-contracts/src/commonMain/kotlin/io/fitplatform/contracts/rank/Points.kt)).
  - Each whole minute of running is a point for 28 days, so the rank says how you run now and drops again without running. A faster minute is worth more, up to twice as much.
  - **Weekly challenges** (Progress), three from Monday to Sunday, 15 points each: run on so many days; so many minutes in all, or one run that long; and a run early, late or at the weekend. How much they ask for is the usual week of the four before, never more, so they fit a new runner too. From 21 December 2026 on.
  - **Seasons** follow the quarters of the year. Points start from nothing in each, and the best rank of every past one stays on the Rank page ([Season.kt](../shared-contracts/src/commonMain/kotlin/io/fitplatform/contracts/rank/Season.kt)).
  - **The end of a season:** for three weeks Town says which rank it came to, until its page was opened: the rank, what was run, and where your friends finished ([SeasonScreen.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/rank/SeasonScreen.kt)). Past seasons on the Rank page open the same page. Whoever has any notification on is told at 10:00 on the first morning of the next.
  - **Runners in your town:** off until you join. Then those who joined there see each other's name and points, nothing else. Apart from playing for streets, which shows other things.
- **People** (Me, Friends and the names in the Feed): a page for everyone with followers, following, rank and runs ([PersonScreen.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/friends/PersonScreen.kt)). People are found by name and followed; each picks whether anyone may follow at once, asks first, or nobody new can. The phone tells of new followers and of those who ask, unless switched off. Two who follow each other are friends, which bets, crews, rivals and races need.
  - **Privacy** (Settings): who sees the runs, whether you are found by name, who can follow you and racing. A single run can be kept to yourself where its name is changed.
- **Points go by pace too:** a minute is worth 1 up to 6:30 a kilometre and more in proportion above that, up to 2 at 3:15 ([Points.kt](../shared-contracts/src/commonMain/kotlin/io/fitplatform/contracts/rank/Points.kt)). Challenges still count minutes.
- **Added by hand** (Record, Settings) or from a GPX file: in the log, the plan and your own numbers, without points, streets, segments or relays. A recording of the same run takes its place.
- **Recording:** it pauses by itself while you stand still, not in a workout or a race, and Android's battery saver is named before the start, as it can cut a run short.
- **Shared pictures and videos** leave out the first and last 400 m around where the run starts and ends; a switch brings them back.
- **Crash reports:** the app writes down where it stopped and sends it by itself at the next start; the admin panel lists them.
- **Friends** (Progress and Me → Friends): this week's points, side by side. A code brings someone in; one made by an email in `ALLOWED_EMAILS` also lets them sign up.
- **Sign-up for everyone:** with a mail account on the server (`MAIL_` settings) a new account confirms its email with a code first, and a forgotten password is set anew the same way. `OPEN_SIGN_UP=true` then lets anyone sign up; without a mail account it stays closed.
  - **Rival:** one friend to beat. The week's points stand on People, with who was ahead in the last 4 weeks.
  - **Crew:** up to 8 runners and one distance a week, a little over what they usually run together (at least 5 km each).
  - **Battle:** two crews, one week from Monday. Each runs against its own goal, and the larger share wins, so a small crew can beat a large one.
  - **Friends' runs** stand in the Feed beside your own, with cheers and comments. Followers see the day, distance and time, not the map.
  - **Race a friend's run** where they allow it: the phone shows the way, a dot for them and the seconds between you, and says it every 500 m and when one passes the other ([Race.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/record/Race.kt)). The race starts where you reach the route. Its first and last stretch are cut off, so it doesn't show where they live.
- **Welcome:** a new account says what it is here for, and lands in the plan builder or on Friends.
- **First 5K:** a plan from walking to 5 km, 27 sessions, three a week, with no pace or heart rate to hold (`FirstFiveK`).
- **The phone comes first:** today's workout starts on the phone from Home or its own page. Sending to a watch shows only where one is connected.
  - The page has the points to the next rank, the day it drops if you don't run, the last 12 weeks and every rank. A climb shows as a card on Town until it is seen.
- **A poster of your year** (Progress → Your year): the shape of every run outdoors in rows, the longest in white, shared as a picture of 1200 × 1800. Shapes only: it shows no place.
- **Your year is ready:** a card on Plan from 28 December to 10 January that plays the year's video, and goes once opened.
- **Last week of the plan** (Plan): from Monday to Wednesday the week before: what was planned, what you ran, and one thing for this week.
- **Legal** (Settings → Legal): terms, privacy policy, community rules and credits. A new account agrees to the terms and to the use of its health data before anything else.
- **Report or block** (a friend, a comment, a runner in town): someone blocked and whoever blocked them no longer see each other.
- **People** (the round button on Feed) is one house ([PeopleHouse.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/friends/PeopleHouse.kt)): a floor for you and each friend by this week's points, a window for each day run, and your next rank as the sign on the roof. Five floors around yours; all of them are a tap away. Someone who doesn't share their runs has the curtains drawn.
- **What Plus holds:** territory (to hold streets, take them and lose them), town runs (Run this loop, Find a route), a street's page, ranks, seasons and the town's ranking, and as before racing yourself, live runs, relays and segments. Free: the feed, friends, points and the friends' leaderboard, plans, recording, trophies, and your own town with the streets you ran. The server decides ([PlusService.kt](../backend/src/main/kotlin/io/fitplatform/backend/plus/PlusService.kt)); the app shows a lock and opens Plus. Everyone has it all until "Plus costs money" is on in the admin panel.
- **Plus:** by the month or the year, with two free weeks set in the stores. Two days before a trial ends, the phone reminds and Plan has a card. Once a month, someone who pays can give 30 days of it to a friend who never had it.
- **A message for everyone:** an admin writes it, and it is on Plan until closed or taken down. The app asks for it every two minutes while in front, which is also how the panel knows who is online; that is kept in memory only.
- **Admin panel** (`/admin` on the server): who is online, numbers by day, people and a page for each, crews, reports, switches, the server's health and a log ([03-api-contracts.md](03-api-contracts.md) §3.2).
- **Leaderboard** (Progress → Leaderboard): friends by this week's points, and the town by the last 28 days. Progress and Your rank keep only your own numbers.
- **Awards:** what you won among your friends in a season that is over, by distance, runs, longest run, climbing and early starts.
- **Your last week:** a card on Plan from Monday to Wednesday, and a page with its days that can be shared.
- **Following:** a note when someone asks to follow you, and an invite link that opens the app with the code filled in. People see each other's pictures, unless turned off under Privacy.
- **Safety link** (Record → Safety link): a web page for someone at home that says you are out and when you finished. Where you were last shows only when the phone was quiet for 15 minutes.
- **Apple Health and Health Connect** (Settings): sleep, heart, steps, weight and runs from other watches come in, and runs recorded here are saved there. It is read only while the app is open, and runs from there come without a map.
- **A run from a watch:** once, a sheet greets it with what is special about it and a button to give it a name or a photo. The Feed tab counts those not looked at. Runs recorded in the app, a history that comes in, and what arrives two days late are left out ([RunArrivals.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/reminders/RunArrivals.kt)).
- **Out of the feed:** the menu on your own card takes a run out of the feed, yours and your friends', while it still counts. The feed's filter lists those taken out. The same menu deletes a run for good; a watch's isn't fetched again.
- **Notifications open their page:** each carries a link (`fitplatform://open/…`, [AppPage.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/AppPage.kt)), which only ever shows a page.
- **Four tabs:** Plan, Feed, Town and You, with the sign that starts a run in the middle. The app opens on Plan: running and plans come first, the town is the game beside them. While something is recorded, every other page has a strip that leads back to it.
- **Town** ([TownScreen.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/town/TownScreen.kt)): your streets from above under the evening sky, with signs over up to three that are about to go.
  - "Run this loop" is as long as today's workout, or your usual run, and goes along the streets you would lose. A workout with steps, a rest day and a day already run have none. Any other run starts from the sign in the middle of the tab bar, on every tab.
  - The saved town shows at once, the server's behind it. The map with its houses is a picture made once and kept; until it is there, the streets are drawn.
  - One piece of news at a time (a season, a rank or a trophy), and one line on the night's sleep or the best hour to run.
- **A street** ([StreetScreen.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/town/StreetScreen.kt)): a lamp for each day of the last 30 that you ran it, whose it is, and how many runs decide it. Nobody else's days are shown.
- **Running** ([RunningPage.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/record/RunningPage.kt)): a road that moves as fast as you do, bends where the route does, and has a stone at each kilometre. The map takes its place with a tap. The small lock is opened by holding it.
- **After a run:** the streets it took get their new sign, over the run on your town.
- **Plan** is a street ([WeekStreet.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/calendar/WeekStreet.kt)): a house for each day, a window for each kilometre, lit once run, and the coming weeks up the road. A tap on a house opens its day.
- **You** is a year of runs ([YearSky.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/progress/YearSky.kt)): a star for each, by its date and higher the further it was, over the months' distances as a skyline. A tap on a star opens the run, a tap on a month's house names it with its distance, a swipe goes to another year. The records are a road sign. The charts are on **Body**, and shoes have their own page.
- **The app opens** with its sign: blank while the phone loads it, then the road runs up it and you run down that road into the app ([Opening.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/ui/Opening.kt)).
- **The first open:** a dark town with one lamp, once on each phone, then the sign-up.
- **Signing in** goes by username or email. Signing up is two short pages, name and username, then email and password twice, and a third for the emailed code. None of them scrolls. Accounts from before choose a username on their account page.
- **Friends** find each other by name or username. An invite is a link and nothing else: no code to type.
- **A street about to go** is told by a note, once until it is safe again, if you play against others, and hangs as a crooked sign on the Android widget.
- **The run on the lock screen** (Android): how far and how fast, the next turn, and what is left of the route. On an iPhone this needs a Live Activity, which isn't built.
- **The race** is on Plan from two weeks before.
- **The map's credit** goes after five seconds; it stays in Settings, with the other licences.
- **Crew page** (Friends → Crew): its distance, relay and weeks against others.
- **German and Albanian**, by the phone's language.
- **Being tried, switched off:** a run through its runner's eyes. Settings, seven taps on the version, First person ([Features.kt](../mobile/domain/src/commonMain/kotlin/io/fitplatform/domain/Features.kt)).
- **Gone:** bets, the treasure run, birthdays, "Then and now", the easy-day card, the bars for the best hour, "If you raced today", and the device names and Garmin notes ([04-garmin-integration.md](04-garmin-integration.md) §4.7).

Still to do:
- The run on an iPhone's lock screen, as a Live Activity.
- Performance: record the baseline profile again, with the new pages, and measure it on a real Android phone.
- Accessibility: a pass by hand with TalkBack and VoiceOver.
- Languages: a native reader for German and Albanian; the server's errors and notes, and workouts' steps as text (see [01-architecture.md](01-architecture.md) §1.6).
- Store listings' screenshots, TestFlight + Play internal testing (need the accounts: [06-your-part.md](06-your-part.md), item 3).
- Terms and privacy policy: shown by the server; your name, contact and country are missing ([06-your-part.md](06-your-part.md), item 10).

## Rough sequencing

```
Phase 0  ███ (Garmin Starter application submitted in week 1)
Phase 1  ██████
Phase 2        ██████
Phase 3              █████            (Personal pull first; push when Starter lands)
Phase 4                   ████████
Phase 5                           ██████   ← blocked until Starter approval
Phase 6                           ██████   (can run before/alongside 5)
Phase 7                                 █████
```
