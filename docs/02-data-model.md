# 2. Database schema (PostgreSQL)

Status: **proposal**. This becomes Flyway migrations, a few per phase.

## 2.1 Conventions

- Primary keys are **UUIDv7** (time-ordered). Mobile can generate IDs offline, and a retried create becomes a no-op.
- **Instants** (`*_at`, activity start, sample times) are `timestamptz` and always written in UTC.
- **Calendar days** (a scheduled workout "on Tuesday 14 Jan", a rest day) are a `date` plus the user's IANA timezone (`user_profile.timezone`). A planned session is a local date, not a moment in time. Storing it as a UTC instant makes workouts jump a day when users travel or the clocks change. Instants become dates only for display and for Garmin scheduling, which also takes a date.
- Units in storage: SI (metres, seconds, m/s), plus bpm for heart rate and steps/min for cadence. Pace (min/km or min/mi) is converted only at the API/UI edge.
- Every external object has an `(provider, external_id)` mapping with a unique constraint. This is the core of duplicate prevention.
- `created_at`, `updated_at`, `version` (optimistic locking) on mutable tables. Soft deletes (`deleted_at`) on user-visible entities, so delta sync can send tombstones.

## 2.2 Two deliberate deviations from the brief's entity list

1. **`ActivityTrackPoint` is a domain type, stored as columnar streams.** One hour at 1 Hz is 3,600 points. As one row per point, 10k users with 300 activities each would be about 10 billion rows. Instead `activity_stream` keeps one row per activity per metric (time, lat, lng, distance, speed, HR, cadence, altitude, power, temperature) as compressed arrays. The API and app still expose `ActivityTrackPoint` objects, assembled from streams and downsampled for the requested resolution. The raw FIT file is also kept in object storage.
2. **`WorkoutStep` is a domain type, stored inside the workout definition (JSONB).** Steps form a tree: repeats contain steps, and repeats can nest. They're always read and replaced as a whole workout. The JSONB document *is* the "platform-independent workout format" the brief asks for. It's schema-versioned and validated by the shared `workout` module on both client and server. A relational step table would add join and reorder complexity without any query that needs it.

If you'd rather have literal tables for either, it's a contained change. Say so before Phase 2 / Phase 4.

## 2.3 Tables

Condensed pseudo-DDL: obvious types are omitted, and `fk` means a foreign key with `ON DELETE CASCADE` from the user. The real Flyway migrations are written per phase.

```sql
-- ── Identity & profile ─────────────────────────────────────────────
user_account (
  id uuid pk, email citext unique not null, password_hash text,  -- argon2id
  status text not null,                -- ACTIVE | DISABLED
  created_at, updated_at
)
refresh_token (id uuid pk, user_id fk, token_hash text unique, family_id uuid,
  expires_at, revoked_at, created_at)  -- rotation; reuse of a revoked token revokes the family

user_profile (
  user_id uuid pk fk, display_name text, birth_date date, sex text,
  height_cm numeric, weight_kg numeric,
  timezone text not null,              -- IANA, e.g. 'Europe/Rome'
  unit_system text not null,           -- METRIC | IMPERIAL
  max_hr int, resting_hr int, lthr int,   -- each nullable, with *_source
  max_hr_source text,                  -- MEASURED | ESTIMATED | USER_ENTERED
  threshold_pace_mps numeric, threshold_pace_source text,
  hr_zones jsonb, pace_zones jsonb,    -- explicit zone boundaries + source
  training_availability jsonb,         -- {mon:{available:true,maxMinutes:60},...}
  preferred_rest_days smallint[],      -- ISO day numbers
  updated_at, version
)

-- ── Devices & integrations ─────────────────────────────────────────
external_integration (
  id uuid pk, user_id fk, provider text not null,   -- GARMIN
  external_user_id text not null,       -- Garmin user id
  access_tier text not null,            -- PERSONAL | STARTER | ENTERPRISE
  access_token_enc bytea, refresh_token_enc bytea, token_expires_at,
  granted_scopes text[],                -- e.g. ACTIVITY_EXPORT, WORKOUT_IMPORT (names per Garmin docs)
  status text not null,                 -- CONNECTED | NEEDS_REAUTH | DISCONNECTED | REVOKED_BY_USER
  connected_at, disconnected_at, last_successful_sync_at, last_error_at, last_error text,
  unique (provider, external_user_id),  -- one Garmin account ↔ one of our users
  unique (user_id, provider)
)
oauth_pending_auth (state text pk, user_id fk, provider, code_verifier_enc bytea,
  redirect_after text, expires_at)      -- PKCE, 10-minute TTL

connected_device (
  id uuid pk, user_id fk, integration_id fk null,
  manufacturer text, product text, serial_hash text, firmware text,
  first_seen_at, last_seen_at,
  unique (user_id, manufacturer, serial_hash)
)                                        -- filled from FIT file_id/device_info messages

-- ── Activities ─────────────────────────────────────────────────────
activity (
  id uuid pk, user_id fk,
  source text not null,                 -- GARMIN | FIT_UPLOAD | MANUAL
  external_id text null,                -- Garmin activity id / summary id
  fit_file_key text null,               -- object storage key
  fit_sha256 bytea null,
  sport text not null, sub_sport text,  -- RUNNING/TRAIL, CYCLING, SWIMMING/LAP, STRENGTH, WALKING, OTHER
  name text, start_at timestamptz not null, start_tz text,
  elapsed_s int, moving_s int, distance_m numeric,
  avg_speed_mps, max_speed_mps, avg_hr, max_hr, avg_cadence, max_cadence,
  total_ascent_m, total_descent_m, calories int,
  training_load numeric, training_load_source text,  -- MEASURED (device) | CALCULATED
  start_lat, start_lng, polyline_simplified text,    -- encoded, ~200 pts, for thumbnails
  device_id fk null, scheduled_workout_id fk null,   -- set by planned-vs-actual matching
  processing_status text not null,      -- RECEIVED | PARSED | FAILED
  deleted_at, created_at, updated_at, version,
  unique (user_id, source, external_id),
  unique (user_id, fit_sha256)
)
create index on activity (user_id, start_at desc) where deleted_at is null;

activity_lap (id uuid pk, activity_id fk, lap_index int, start_at, elapsed_s, moving_s,
  distance_m, avg_speed_mps, avg_hr, max_hr, avg_cadence, ascent_m, descent_m,
  trigger text,                         -- MANUAL | DISTANCE | WORKOUT_STEP | ...
  workout_step_index int null,          -- FIT wkt_step_index: links laps to planned steps
  unique (activity_id, lap_index))

activity_stream (activity_id fk, metric text,  -- TIME_OFFSET, LAT, LNG, DISTANCE, SPEED, HR,
  encoding text, data bytea,            --   CADENCE, ALTITUDE, POWER, TEMPERATURE
  sample_count int, primary key (activity_id, metric))

personal_record (id uuid pk, user_id fk, sport, record_type text,  -- 1K, 5K, 10K, HM, M, LONGEST_RUN …
  value numeric, activity_id fk, achieved_at, superseded_at null,
  unique (user_id, sport, record_type, activity_id))

performance_metric (id uuid pk, user_id fk, metric text,   -- VO2MAX, LTHR, THRESHOLD_PACE, RESTING_HR,
  value numeric, unit text, measured_on date,               --   HRV, CTL, ATL, TSB, RACE_PREDICTION_5K …
  source text not null,                 -- GARMIN_DEVICE | CALCULATED | USER_ENTERED
  method text null,                     -- e.g. 'riegel', 'banister-trimp' for CALCULATED
  source_ref text null,
  unique (user_id, metric, measured_on, source))

-- ── Training ───────────────────────────────────────────────────────
training_plan (
  id uuid pk, user_id fk, goal_type text,  -- 5K,10K,HALF,MARATHON,GENERAL,ENDURANCE,FITNESS
  race_date date null, target_time_s int null,
  start_date date, end_date date,
  status text,                          -- DRAFT | ACTIVE | PAUSED | COMPLETED | ABANDONED
  inputs jsonb,                         -- snapshot of fitness inputs used to generate it
  generator text, generator_version text,
  paused_at, approved_at, created_at, updated_at, version
)
training_week (id uuid pk, plan_id fk, week_index int, starts_on date,
  phase text,                           -- BASE | BUILD | PEAK | TAPER | RECOVERY | RACE
  planned_distance_m, planned_duration_s, planned_load, notes text,
  unique (plan_id, week_index))

scheduled_workout (
  id uuid pk, user_id fk, plan_id fk null, week_id fk null,
  scheduled_on date not null,           -- local date in user tz
  kind text not null,                   -- WORKOUT | REST | RACE
  sport text, title text, description text,
  definition jsonb null,                -- WorkoutDefinition (schemaVersion inside)
  est_duration_s, est_distance_m, est_load,   -- computed by shared estimator
  status text not null,                 -- PLANNED | COMPLETED | SKIPPED | MISSED | REPLACED
  completed_activity_id fk null, compliance jsonb null,
  replaced_by_id fk null, deleted_at, created_at, updated_at, version
)
create index on scheduled_workout (user_id, scheduled_on) where deleted_at is null;

workout_synchronization (
  id uuid pk, scheduled_workout_id fk, provider text,      -- GARMIN
  external_workout_id text null, external_schedule_id text null,
  synced_definition_hash bytea null,    -- what Garmin currently has; detects drift
  synced_date date null,
  desired_state text not null,          -- PUBLISHED | DELETED
  state text not null,                  -- PENDING | IN_FLIGHT | SYNCED | UNSUPPORTED | FAILED | OUTCOME_UNKNOWN
  unsupported_reasons jsonb null,       -- from converter: e.g. ["SPORT_NOT_SUPPORTED:OPEN_WATER"]
  attempts int, next_attempt_at, last_error text,
  unique (scheduled_workout_id, provider)
)

-- ── Sync infrastructure ────────────────────────────────────────────
inbound_event (                         -- every Garmin webhook, persisted before 200 OK
  id uuid pk, provider, event_type text, dedup_key text not null,
  payload jsonb, received_at, processed_at null, status, error text,
  unique (provider, event_type, dedup_key)
)
sync_job (                              -- outbox + work queue
  id uuid pk, job_type text, dedup_key text, payload jsonb,
  status text,                          -- READY | RUNNING | SUCCEEDED | FAILED_RETRYABLE | DEAD
  attempts int, max_attempts int, run_after timestamptz, locked_by, locked_until,
  last_error text, created_at, updated_at,
  unique (job_type, dedup_key) where status in ('READY','RUNNING','FAILED_RETRYABLE')
)
synchronization_history (               -- user-visible log ("Imported Morning Run", "Publish failed: …")
  id uuid pk, user_id fk, provider, direction text,  -- INBOUND | OUTBOUND
  operation text, entity_type, entity_id uuid, outcome text,  -- SUCCESS | FAILED | SKIPPED
  message text, job_id fk null, retryable boolean, occurred_at
)
idempotency_record (user_id, key text, request_hash bytea, response jsonb, created_at,
  primary key (user_id, key))           -- for mobile POSTs with Idempotency-Key, 24h TTL
change_log (seq bigserial pk, user_id, entity_type, entity_id, op, changed_at)
                                        -- drives GET /sync/changes for the mobile cache
```

### As built in Phase 2 (`V2__activities.sql`)

The activity tables follow the sketch above, with these changes:

- `run_easy_pace` (`V27`): each run's pace at an easy heart rate, worked out from its samples once and again only when the zone changes; a null pace is a run that wasn't easy.
- `personal_record` became `activity_best_effort`: each run keeps its fastest stretch per standard distance, and records are a query over those. Importing old activities after new ones, or deleting one, keeps records right without "superseded" bookkeeping.
- `start_tz` became `utc_offset_s`. A FIT file records the local time offset, not a zone name like Europe/Rome.
- `connected_device` is deferred: the recording device's manufacturer, product and firmware are columns on `activity` until Garmin sync (Phase 3) needs a device list.
- No `processing_status`: imports are processed before the upload request returns, so an activity row exists only once parsing succeeded.
- Streams are stored as gzip-compressed, scaled, delta-encoded varints with an explicit "no value" marker (`StreamCodec`); a 26-minute run's 1 Hz time column packs into a few hundred bytes.
- Deleting an activity keeps the row as a tombstone (`deleted_at`) for sync, and removes its laps, samples, best efforts and the stored file right away. The tombstone keeps only the id, sport and start time: the route, start place, name, file name and every measurement are cleared.
- Measurements are `double precision` rather than `numeric`.
- `V3__sync_sequence.sql` adds the `sync_seq` sequence and `activity.change_seq`, set on every insert and delete, for `/sync/changes` (§3.4 of the API contracts).

### As built in Phase 4 (`V4__training_plans.sql`)

The training tables follow the sketch above, with these changes:

- `training_plan.goal` (was `goal_type`) is one of `FIVE_K`, `TEN_K`, `HALF_MARATHON`, `MARATHON`, `GENERAL_FITNESS`; endurance goals wait for plans in other sports. The plan also keeps its goal pace, its warnings, and `paused_on`, the local day it was paused. A partial unique index allows one `ACTIVE` or `PAUSED` plan per user.
- `inputs` keeps each input with where it came from: typed in, from the profile, or measured from the last 4 weeks of runs.
- A draft's workouts are rows of `scheduled_workout` from the start. The calendar and sync leave out workouts of `DRAFT` plans, so approving a draft is a status change.
- `training_week` has no id: `(plan_id, week_index)` is the key. Its planned volume is the volume as generated. The plan and calendar endpoints add up the workouts as they are now, after moves and skips.
- `scheduled_workout` has no `week_id`: a workout belongs to the calendar week of its date. Rest days are not rows: a day of the current plan with nothing planned is a rest day. The estimate is one `jsonb` value (`WorkoutEstimate`, with the reasons for any unknown value) instead of three columns.
- Statuses are `PLANNED`, `COMPLETED` and `SKIPPED`. A missed workout is a planned one whose day has passed: nothing is stored for it. `REPLACED` waits for a template library: a workout's definition is edited in place.
- `training_plan` and `scheduled_workout` take a `change_seq` on every write, under the same per-user lock as activities, ready for the Calendar tab's offline copy.
- `plan_advice_answer` keeps which suggestions were answered and when, so none is asked twice; the suggestions themselves are worked out on reading and never stored.
- `plan_break` keeps a break's days and, as JSON, the workouts as they were before it, to put them back when it ends early.
- `V5__workout_matching.sql` adds to `scheduled_workout` `matched_by` (`AUTOMATIC` or `MANUAL`) and `matched_at`. A unique index lets an activity complete one workout at most. `compliance` holds the whole comparison; workout reads take only its `summary`. `workout_match_dismissal` remembers the (workout, activity) pairs the user unmatched or declined, so they are not suggested again. There is no `activity.scheduled_workout_id`: the link lives on the workout only.

### As built in Phase 3 (`V9__external_integration.sql`)

The connection tables follow the sketch above, with these changes:

- `external_user_id` is nullable: Garmin's user id comes from its API, read once the API client exists (it needs Garmin's documentation). The unique `(provider, external_user_id)` still holds for rows that have one.
- Tokens are AES-256-GCM with a key from the environment (`TOKEN_ENCRYPTION_KEY`): a random nonce, then the ciphertext and tag. Each value is bound to its column and its person as associated data, so a token copied to another row or column fails to decrypt.
- `oauth_pending_auth` has no `redirect_after`: the browser always goes back to the app's own link. Its code verifier is encrypted the same way. A state is deleted when used, and expired ones are swept when a new sign-in starts.
- `connected_device`, `inbound_event`, `sync_job` and `synchronization_history` come with Garmin's push tiers, when there is something to queue and record.
- **`V11__garmin_sync.sql`**, for the sync with a Personal API key. `garmin_activity` keeps what came of each Garmin activity (`IMPORTED`, `DUPLICATE`, `NO_FILE`, `UNREADABLE`, `FAILED` with its tries), so none is downloaded twice and one deleted here stays deleted. `garmin_history` keeps how far back the older ones have been fetched. With a Personal key `external_integration` has no tokens: the key is in the server's settings, and the access token it buys is only in memory.
- **`V13__garmin_vo2max.sql`** keeps Garmin's own VO2max for running, a row for each day Garmin has one (`garmin_vo2max`), and how far back it has been asked for (`garmin_history.vo2max_from`). The app's own estimate is never stored: it is worked out when asked for.
- **`V16__garmin_health.sql`** keeps Garmin's sleep, HRV, resting heart rate, Body Battery and weight, a row a day (`garmin_health_day`, each kind filled in on its own), how far back each kind has been asked for (`garmin_health_sync`), and Garmin's heart rate zones (`garmin_hr_zones`). **`V17__steps_stress.sql`** adds steps, the step goal and the average stress level to `garmin_health_day`, and reads the summaries again.
- **`V18__shoes.sql`** adds running shoes (`shoe`: name, the distance it had run before it was added, the default, retired or not, and the day from which new runs get it) and `activity.shoe_id` (set null when the shoe is deleted). At most one default per user and never a retired one, both enforced by the table. A shoe's distance is worked out on reading: its start distance plus the runs done in it.
- **`V19__garmin_numbers.sql`** adds Garmin's training effect to `activity` (`garmin_aerobic_te`, `garmin_anaerobic_te`, 0.0 to 5.0, and `garmin_te_label`, its main benefit as Garmin names it), a day's intensity minutes to `garmin_health_day` (moderate, vigorous and the weekly goal), and `garmin_fitness`: Garmin's fitness age with the age it compared it to, and the first day of Garmin's week. It sets the daily summaries to be read again a year back, and Garmin's activity list to be gone through again, so runs already here get their training effect without being downloaded twice.
- **`V28__gym_session.sql`** keeps what was lifted, per activity (`gym_session`), and goes with it. **`V29__town_streets.sql`** keeps a town's streets from OpenStreetMap (`town_streets`), looked up once for everyone who runs there. Which of them someone ran is worked out from their runs, never stored. **`V30__street_sharing.sql`** adds `user_profile.share_streets`: whether someone plays for the streets against others, off until turned on. **`V31__town_rank.sql`** adds `user_profile.share_rank`: whether someone is in their town's ranking, off until they join. The points are worked out on reading, never stored.
- **`V32__friends.sql`** keeps invite codes (`invite`: who made it, until when, who used it) and friends (`friendship`, one row each way), and lets a plan have the goal of a first 5K.
- **`V33__rivals_crews_cheers.sql`** keeps the friend someone wants to beat (`rival`), crews and who is in them (`crew`, `crew_member`), cheers for runs (`cheer`) and whether friends see your runs (`share_runs`, off at first). Scores and goals are worked out from the runs each time.
- **`V34__email_code.sql`** keeps the codes sent by email (`email_code`): a hash, by address and purpose, gone after a day.
- **`V35__comments_ghosts_battles.sql`** keeps comments under runs (`run_comment`), whether friends can race your runs (`share_routes`, off at first) and battles between two crews (`crew_battle`), with the result once the week is over.
- **`V36`** (live runs, relays, bets, segments, the treasure run, Plus) keeps who is out running now and the cheers sent to them, a crew's relay, a bet between two friends, segments and each run's time on them, the week's hidden spot of a town and who found it, and what someone paid for or was given.
- **`V37__terms_safety_admin.sql`** adds to `user_account` which terms were agreed to and when, the role (`USER` or `ADMIN`) and Plus as a gift; and keeps who blocked whom (`user_block`), what was reported (`report`), the admin's switches (`server_switch`) and what admins did (`admin_log`).
- **`V38__news_gifts.sql`** marks a subscription's free trial on `plus`, and keeps presents of Plus between friends (`plus_gift`, once for each person) and the message for everyone (`announcement`).
- **`V39__birthdays.sql`** adds whether friends hear about your birthday (`user_profile.share_birthday`, off at first), and keeps who wished whom a happy one (`birthday_wish`, once for each birthday).
- **`V40__follows_privacy_crashes.sql`** keeps who follows whom (`follow`, `accepted` once they said yes; two accepted ways are a `friendship`), who sees someone's runs (`user_profile.runs_for`: `EVERYONE`, `FOLLOWERS` or `ME`, instead of `share_runs`), whether they are found by name (`findable`), whether one activity is theirs alone (`activity.hidden`), and where the apps stopped by themselves (`crash_report`, for 90 days).
- **`V41__pictures_awards_safety.sql`** keeps whether others see the profile picture (`user_profile.photo_shown`; off for those who had one before), what someone won in a season that is over (`season_award`), and the page for someone at home (`safety_link`: one run at a time, forgotten after a day).
- **`V42__phone_health.sql`** keeps a day as the phone's health app has it (`phone_health_day`). Where Garmin has any day the phone's aren't shown, so the two are never mixed. Activities from there have the source `HEALTH`.
- **`V43__who_may_follow.sql`** keeps who may follow someone (`user_profile.follow_rule`: `ANYONE`, `ASK` or `NOBODY`) and whether a new follower is news to the one followed (`follow.known`).
- **`V44__run_streets.sql`** keeps what a run did in its runner's town (`run_streets`: the pieces of street, and where it began and ended), worked out once from its recording and gone with it, and the town most of someone's runs start in (`runner_town`), so that the streets answer only looks at players of the same town. A run more or less sets the town back to unknown; it is worked out when somebody asks.
- **Left in place:** `bet`, `treasure`, `treasure_find`, `birthday_wish` and `share_birthday` belong to parts the app no longer has. Nothing writes to them; what is in them stays in the export and goes with the account.
- **`V45__door.sql`** gives everyone a random value (`user_profile.door`) that says which way the circle hidden around their home is shifted. It never leaves the server: no answer and no export has it.
- **`V46__username.sql`** gives an account a username (`user_account.username`, in lower case, one of a kind; null until one is chosen).
- **`V47__run_feeling.sql`** gives a workout how it felt (`scheduled_workout.feeling`: `EASY`, `RIGHT` or `HARD`; null until said, and only while completed). A plan's purpose and wishes are in its `inputs`.
- **`V48__whose_run.sql`** adds an index on when a run started, to find the same run in someone else's log.

## 2.4 Mobile cache (SQLDelight)

The mobile database mirrors what the screens need, not the whole server schema: `activity` (summary fields + simplified polyline), `activity_detail_cache` (downsampled streams and laps, LRU-evicted), `scheduled_workout`, `training_plan`, `training_week`, `profile`, `integration_status`, `sync_cursor`, and `pending_mutation` (offline writes with an idempotency key, replayed in order).

**As built in Phase 2:** `cached_activity` (the server's `ActivitySummaryDto` as JSON, plus indexed user, start time and sport) and `sync_cursor` (the last applied `nextSince` per user), next to Phase 1's `cached_profile`. Sync applies each page and moves the cursor in one transaction. Sign-out clears both tables. Existing installs get them through the SQLDelight migration `1.sqm` (schema version 2).

`cached_activity_detail` (schema version 3, migration `2.sqm`) keeps the detail and chart samples (`ActivityDetailDto` and `ActivityStreamsDto` as JSON) of each activity the user has opened, so it opens again offline. It is replaced on every online open, removed with the activity (a sync `DELETE`, or a `404` when opening one deleted elsewhere) and cleared on sign-out. Offline, the header and name come from `cached_activity`, which sync keeps current. Setting a run's shoe changes its saved detail too. The list of shoes is kept in the phone's settings, one copy per account, as JSON.

**As built in Phase 4** (schema version 4, migration `3.sqm`): the calendar is kept as the server sends it, not rebuilt from mirrored tables. The `scheduled_workout`, `training_plan` and `training_week` tables above are not built: the server works out rest days, weekly volumes and match suggestions, and the app shows them.
- `cached_calendar_week`: each week fetched (`CalendarWeekDto` as JSON), keyed by user and Monday. It is replaced on every fetch, and weeks not fetched for 180 days are dropped. A change to a workout (skip, move, match, delete) is written into the saved weeks at once; the week's totals catch up on the next fetch.
- `cached_training_state`: the current plan as of the last fetch.
- `cached_workout_comparison`: each step-by-step comparison opened, dropped when the workout is unmatched.

Sign-out empties every table through one cleanup created when the app starts, not through each repository.
