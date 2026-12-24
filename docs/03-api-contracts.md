# 3. Backend API contracts (v1)

Status: **proposal**, except §3.2 auth and profile (**implemented**, Phase 1), the §3.3 activity endpoints marked implemented (Phase 2), and the §3.6 plan, calendar and workout endpoints listed as built (Phase 4). The DTOs live in `shared-contracts/api` as Kotlin classes.

**OpenAPI:** [`backend/openapi.json`](../backend/openapi.json) (OpenAPI 3.1) describes exactly the implemented endpoints. It is generated from the backend's code, not written by hand: routes and parameters from Spring, JSON schemas from kotlinx.serialization (the library that writes the JSON). CI fails when it no longer matches the code, sends real requests to every operation and checks them against it, and checks it against the OpenAPI standard. After an API change, run `./gradlew :backend:updateOpenApi` and commit the file. This page stays the place for conventions and plans.

## 3.1 Conventions

- Base path `/api/v1`. JSON, camelCase. Instants are ISO-8601 UTC (`2026-12-13T06:31:00Z`); calendar days are ISO dates (`2026-12-15`).
- Auth: `Authorization: Bearer <access JWT>`. All resources are scoped to the caller: no user IDs in paths.
- Errors are `application/problem+json` (RFC 9457) with a stable `code`, e.g. `GARMIN_NOT_CONNECTED`, `WORKOUT_INVALID`, `VERSION_CONFLICT`.
- Writes accept `Idempotency-Key` (UUID, scoped per user, kept 24 h). A replay returns the stored response with `Idempotent-Replayed: true`; the same key with a different body is `422 IDEMPOTENCY_KEY_REUSED`; a request still in flight is `409 IDEMPOTENCY_IN_PROGRESS`.
- Updates of versioned resources take `If-Match: "<version>"` (the `ETag` from the last read). A stale version is `412 VERSION_CONFLICT`; a missing header is `428 PRECONDITION_REQUIRED`, so a client can never overwrite another device's change by accident.
- List pagination is cursor-based: `?cursor=…&limit=50` → `{ "items": [...], "nextCursor": "…" }`.
- Units follow §2.1 (SI). The client formats pace and imperial units.

## 3.2 Auth and profile

| Method | Path | Notes |
|---|---|---|
| POST | `/auth/register` | `{email, password, displayName, timezone, username?, inviteCode?, emailCode?}` → `201` + `TokenResponse`. `409 EMAIL_TAKEN` or `USERNAME_TAKEN`. A username is 3 to 20 of a–z, 0–9 and `_`, in any case, kept in lower case. Where the server can send email, `403 EMAIL_CODE_NEEDED` first: the same again with the emailed `emailCode` makes the account |
| POST | `/auth/password/forgot` | `{email}` → `204`, whether or not it has an account; emails a code if it has. `503 EMAIL_NOT_CONFIGURED` |
| POST | `/auth/password/reset` | `{email, code, newPassword}` → `TokenResponse`; every other sign-in ends |
| POST | `/auth/login` | `{email, password}`, where `email` can be the username → `TokenResponse {userId, accessToken, accessTokenExpiresInSeconds, refreshToken, refreshTokenExpiresInSeconds}`. `401 INVALID_CREDENTIALS` |
| POST | `/auth/refresh` | `{refreshToken}` → new `TokenResponse`; the old refresh token is revoked. Reusing a revoked token revokes the whole token family (stolen-token defence) → `401 INVALID_REFRESH_TOKEN` |
| POST | `/auth/logout` | `{refreshToken, pushToken?}` → `204`; revokes that device's token family only, and stops pushes to `pushToken` (§3.4) |
| GET | `/me/profile` | `ProfileDto` + `ETag: "<version>"`. HR values carry a source: `MEASURED`, `CALCULATED` or `USER_ENTERED` |
| PUT | `/me/profile` | Full `UpdateProfileRequest` (display name, timezone, units, birth date, sex, height, weight, max/resting HR, rest days). Requires `If-Match`. Body measurements are stored and sent in metric (cm, kg); the app currently edits them in metric too, even for imperial users (imperial entry is a planned polish item). HR zones and availability arrive with the training engine (Phase 4) |
| GET | `/me/export` | A ZIP (`Content-Disposition: attachment`) of everything stored about you: `README.txt`; `account.json` (`AccountExportDto`: account, profile, records, plans with their weeks and workouts, your own workouts, the coach's proposals and every model request); and per activity `activities/<date>_<id>.json` (`ExportedActivityDto`: the detail and every recorded sample) plus the file you imported, as uploaded. Streamed, never held in memory. Not included: the password hash, tokens, idempotency records |
| GET, PUT | `/me/account` | `AccountDto`: email, username, phone number, since when. `PUT {phone, username?}` changes both: a phone of null or blank takes it away, a username of null leaves it (`409 USERNAME_TAKEN`); the email can't be changed |
| PUT, DELETE | `/me/health` | Days and activities from the phone's health app: at most 40 days and 200 activities at once. Sending a day again replaces it, a known activity is skipped. `DELETE` takes the days away, activities stay |
| GET, POST, DELETE | `/me/photo` | The profile picture, a JPEG the app has cropped: at most 1 MB and 2048 pixels a side. `POST` as multipart `file`. `GET` answers `404` without one and `304` for the `ETag` in `If-None-Match` |
| POST | `/me/password` | `{currentPassword, newPassword, refreshToken?}` → `204`; the other devices are signed out. `403 INVALID_CREDENTIALS` for a wrong current password. Ignores `Idempotency-Key`, like `/me/delete` |
| POST | `/me/delete` | `{password}` → `204`: deletes the account; every table cascades from it, then its stored files are removed. `403 INVALID_CREDENTIALS` for a wrong password (403, not 401, so the app doesn't refresh tokens for nothing); `404` if already deleted, which the app treats as done. Ignores `Idempotency-Key`, so no fingerprint of a request with a password is stored. **Not built yet:** once Garmin is connected (Phase 3), deletion must also deregister the user from Garmin |

| PUT | `/me/terms` | `{version}`: agrees to the terms. `AccountDto.termsVersion` says to which; the app asks again when `Terms.VERSION` is higher |

### Safety

| Method | Path | Notes |
|---|---|---|
| POST | `/safety/reports` | Reports a person, or one of their comments; at most 20 a day |
| GET, POST, DELETE | `/safety/blocks[/{id}]` | Those you blocked. Neither sees the other any more, anywhere |
| GET, POST, DELETE | `/safety/link` | The page for someone at home, `/watch/{token}` on the server, without an account. `POST` makes a new address and ends the one before |
| POST | `/safety/run` | How the run goes, about once a minute, or that it is over (`doneAt`). The page shows the last place only after 15 quiet minutes, and forgets the run after a day |

Names, comments and crew names with a word from `rude-words.txt` are refused.

### Admin

`/admin/**` under the API answers `403` to anyone who isn't an admin: an email in `ADMIN_EMAILS` (`ALLOWED_EMAILS` when unset), or someone one of those made admin. It is asked in the database at each request, so taking the role away works at once. The panel is a page of the server, `/admin`:

- **Overview:** who is online now, counts, a message for everyone's first page, people, activities and new accounts by day (7 days to a year), what people use, and four switches: open sign-up, everyone can invite (otherwise only the owner's codes let someone new in), comments, Plus costs money.
- **People:** search, filters, sorting, saving the list as a file, and a page for each: counts, friends, crew, what is linked, reports and what admins did; close, sign out, gift Plus for a time, clear a name, make admin, delete. Never routes or health data.
- **Crews:** clear a name, close one. **Reports:** open and settled.
- **Server:** memory, disk, database, requests, the slowest addresses, what is set up, and the last warnings; all since it started.
- **Log:** what admins did.

## 3.3 Activities

**Implemented (Phase 2, backend):** import, list, detail, streams, delete and `GET /me/records`, as described in "As built" below the table. `/sync/changes` is built too (see §3.4).

| Method | Path | Notes |
|---|---|---|
| GET | `/activities?sport=&from=&to=&planId=&cursor=` | Summaries for the list (includes `polylineSimplified`) |
| GET | `/activities/{id}` | Full summary + laps + splits + device + `dataSources` |
| GET | `/activities/{id}/streams?metrics=HR,SPEED,ALTITUDE,LAT,LNG&maxPoints=1000` | Downsampled (largest-triangle) series for charts and maps |
| POST | `/activities` | One that wasn't recorded, told by hand. Its `source` is `MANUAL`, as with a GPX file: in the log and the plan, without points, streets or games |
| POST | `/activities/import` | `multipart/form-data` FIT or GPX file → 202 `{importId}`. Deduplicated by hash and fuzzy match. Up to 32 MB a file, 1 GB unpacked and 500,000 samples; other requests at most 1 MB. |
| GET | `/activities/imports/{importId}` | Processing status |
| PUT | `/activities/{id}` | `{name, note?, hidden?}`: your title (up to 100 characters), note (up to 1000), and whether it stays out of the feed. A sync never overwrites them |
| POST | `/activities/{id}/photos` | A JPEG as multipart `file`, at most 1 MB and 2048 pixels a side; up to six a run |
| GET, DELETE | `/activities/{id}/photos/{photo}` | One photo |
| DELETE | `/activities/{id}` | Soft delete |
| GET, POST | `/journeys` | Journeys to real cities, newest first. `POST {cityId}` looks up the road from the town of your last outdoor run and replaces one that hasn't arrived; `503 ROADS_UNAVAILABLE` when the road can't be looked up |
| DELETE | `/journeys/{id}` | Gives it up |
| GET | `/streets/routes?area=` | One loop through an area of the territory, along what isn't yours there or could be lost |
| GET | `/streets/routes?meters=&loose=` | Up to three loops of about that length (2 to 30 km) through streets you haven't run, from where your runs usually start; with `loose=true` past those of yours about to go, while one run saves any. `saves` names the streets a loop saves, `streets` every street on the way with where it begins. Empty until the town's streets are here |
| GET | `/streets/street?name=` | One street of your town: its line, the days you ran it, who has it, and on how many more days you or a rival have to run it. Of others never a day |
| GET | `/streets/runs/{id}` | The streets a run of yours took, and from whom, and those it saved from going; empty after a week, and without Plus |
| PUT | `/streets/sharing` | `{sharing}`: play for the streets against the others in your town, or stop. While on, `territory.others` lists them with what they hold; they see your name and yours, never near where your runs start or end |
| GET, PUT | `/rank/town` | The runners of the town where most of your runs start who joined its ranking, most points first; empty until you join. `PUT {joined}` joins or leaves. The others see your name and points, nothing else |
| GET | `/people?q=` | People by the start of any word of their name, at least 2 letters. Only those who let themselves be found, and those you have to do with |
| GET, PUT | `/people/privacy` | `{runs, findable, photo, follow}`: who may follow you (`ANYONE` at once, `ASK` first, `NOBODY` new), who sees your runs (`EVERYONE`, `FOLLOWERS`, `ME`), whether you are found by name and username, and whether others see your picture |
| GET | `/people/requests` | Who asks to follow you, and in `newFollowers` who began to by themselves in the last 14 days. `PUT /people/requests/{id}` lets them, `DELETE` says no; they aren't told |
| GET | `/people/{id}` | Someone's page: name and counts for anyone; points and runs for those who may see them (`open`) |
| GET | `/people/{id}/photo` | Their picture, where they show it: `404` otherwise |
| PUT, DELETE | `/people/{id}/follow` | Follow, at once or by asking, or stop. Two who follow each other are friends |
| DELETE | `/people/{id}/follower` | Take away a follower |
| GET | `/people/{id}/followers`, `/people/{id}/following` | Those lists, where the page is open to you |
| POST | `/crashes` | Where the app stopped by itself, without the error's own words |
| GET, POST | `/friends` | You and your friends, most points this week first, with the `days` each ran this week, `null` for who doesn't share runs. `POST {code}` uses a friend's code: you are both on each other's list from then on |
| DELETE | `/friends/{id}` | Takes you both off each other's list |
| POST | `/friends/invites` | A code for one friend: 8 letters, once, for 14 days. `opensAccount` says whether it also lets someone sign up |
| PUT | `/friends/rival` | `{id}`: the friend to beat, or null. `GET /friends` then has `rival`: both sides' points this week, and who was ahead in the last 4 weeks |
| PUT | `/friends/sharing` | `{sharing, racing}`: let followers see your runs of the last 28 days, and friends race them. Racing is off at first; the route goes out only for a race |
| GET | `/friends/season` | The season that ended last: you and your friends by the most points each had on a day of it |
| GET | `/friends/awards` | What you won among your friends in seasons that are over |
| PUT | `/friends/runs/{id}/cheer` | `{on}`: cheer a friend's run, or take it back |
| POST | `/friends/runs/{id}/comments` | `{text}`: up to 140 characters under a friend's run or your own. `DELETE /friends/comments/{id}` takes away your own, or any under your run |
| GET | `/friends/runs/{id}/ghost` | A friend's run to race: the way with both ends cut off, and the seconds at each of its points without the pauses |
| GET | `/activities/{id}/replays` | Your run beside those of friends you may race, from the last 28 days: the longest stretch of at least 1 km you both ran in one direction, each with its line and seconds, one per friend. Theirs is cut at both ends as for a race |
| POST | `/friends/crew/battles` | `{crewId}`: ask another crew for a battle, over the next whole week. `PUT /friends/crew/battles/{id}` `{yes}` accepts, refuses or takes back |
| POST, PUT | `/friends/crew` | `POST {name}` starts a crew, `PUT {id}` joins a friend's, `{id: null}` leaves. Up to 8 runners, one distance to run together each week |
| GET | `/weather?lat=&lng=&zone=` | The forecast around a tenth of a degree: about three days by the hour, about two weeks by the day. `503 WEATHER_UNAVAILABLE` while there is none |
| GET | `/map/streets/{z}/{x}/{y}.pbf` | A tile of the map (Shortbread layout), without a token: the server's own, or `302` to VersaTiles' |
| GET | `/map/{z}/{x}/{y}.pbf` | The same in the layout older apps draw (OpenMapTiles), from OpenFreeMap where the server has none. `503 MAP_UNAVAILABLE` while that can't be asked |
| GET | `/map/fonts/{font}/{range}.pbf` | The letters for the map's names, the same way |
| GET | `/streets` | The streets of the town where most of your runs start, which of them you ran, what each run added and how much of the town was run after it, and `territory`: those run in the last 30 days, those run on 3 days or more, what goes within a week, in `loose` what goes in under 3 days or with a rival's next run, in `areas` the town in hexagons with who holds each, and in `news` the areas that changed hands with a run of the last 7 days: all yours won, and what others took from you, with the day but not the hour. Without Plus `territory` is null, and `/streets/routes`, `/streets/street`, `/rank/town` and starting to play answer `402 PLUS_NEEDED`; to stop playing or leave the ranking always works. `status` is `LOOKING` until the town's streets are here, `NO_RUNS` without a run outside |
| GET | `/gym` | Every strength session with a log |
| GET | `/cities?q=` | Cities whose name starts with `q`; without it, the nearest capitals |
| GET, POST | `/plans/{id}/letter` | A letter to yourself on race day, written once. Its text is held back until that day |

Every metric carries its provenance, so the UI and the coach never present an estimate as a measurement:

```json
{ "id": "0193…", "sport": "RUNNING", "startAt": "2026-12-13T06:31:00Z", "startTz": "Europe/Belgrade",
  "distanceM": 10012.4, "movingS": 2730, "avgSpeedMps": 3.667,
  "avgHr": 152, "trainingLoad": { "value": 118, "source": "CALCULATED", "method": "banister-trimp" },
  "vo2max": { "value": 54, "source": "GARMIN_DEVICE" },
  "source": "GARMIN", "attribution": "Garmin" }
```

**As built (Phase 2).** Where it differs from the table above:

- `POST /activities/import` processes the upload before answering: `200` with one result per FIT file (`IMPORTED`, `DUPLICATE` with the existing activity id, or `FAILED` with a reason) plus a count of non-FIT files skipped. There is no `importId` or status endpoint; a background job arrives with Garmin sync (Phase 3), which needs a job queue anyway. Uploads are at most 100 MB (`413` beyond); a ZIP may contain ZIPs (two levels), up to 20,000 files and 1 GB unpacked. Not a FIT or ZIP file, or a ZIP without FIT files: `422 UNSUPPORTED_FILE`.
- Duplicates: the same file (SHA-256) or the same sport starting within 60 s of an activity you already have. A run recorded by the phone (`DeviceDto.isPhone`) is one too when at least half of it overlaps another; a watch's replaces the phone's, unless that has a note or photos. Imports are safe to retry, so they skip the `Idempotency-Key` mechanism.
- `GET /activities` filters are `sport`, `from`, `to` (ISO instants) plus `cursor` and `limit` (1-100, default 30); `planId` waits for plans (Phase 4).
- Streams are reduced by bucket means aligned across metrics (position, distance and time from the bucket's middle sample), not largest-triangle, so one scrub position reads every chart at the same moment. `maxPoints` 10-5000, default 1000. Missing samples are `null`, never filled in.
- Provenance: `trainingLoad` is `CALCULATED` (`edwards-trimp`, from your max HR; empty without one); `deviceTrainingLoad` is the watch's own value (`DEVICE`). Garmin's own VO2max is on `GET /progress` (`garminVo2max`), beside this app's estimate (`vo2max`), and so are the race times Garmin predicts, as copied from the watch (`garminPredictions`). `PUT /progress/garmin-predictions` `{distanceMeters, seconds}` sets one of the four distances, and `seconds: null` clears it. Moving time, splits and best efforts are calculated from the recorded samples. Cadence is steps/min for running, walking and hiking, rpm otherwise (`cadenceUnit`).
- `GET /progress` also has `recovery`, Garmin's own health numbers, all measured, none estimated: `lastNight` (sleep and its stages in seconds, `sleepScore`, `hrv` in ms, `hrvStatus` and Garmin's balanced range), today's `bodyBattery`, `restingHr`, `steps`, `stepGoal` and `stress` (0 to 100), the newest `weightKg`, and `weeks` (averages of the days Garmin has; null for a week without any). `recovery` is null until Garmin has sent any of them.
- Shoes (`V18`): `GET`/`POST /me/shoes`, `PATCH`/`DELETE /me/shoes/{id}`. Each shoe has `distanceM` (what it had run when added plus each run in it), `runs`, `isDefault` and `retired`. The first shoe becomes the default; a run imported from then on gets the default shoe if it is a run (`RUNNING`), set when the activity is saved. `PUT /activities/{id}/shoe` `{shoeId}` sets or (with `null`) takes away the shoe of one activity; the detail carries `shoe` `{shoeId, name}`. Garmin's Personal API has no gear, so shoes are kept here only.
- `GET /progress` has `easyPace`: the middle pace of each month's easy runs over 12 months, `CALCULATED`, all at one heart rate (`fromBpm` to `untilBpm`, your zone 2 now). Null until two months have one.
- Garmin's numbers (`V19`): an activity's detail has `trainingEffect` `{aerobic, anaerobic, label}` when Garmin's activity list had one. `GET /progress` has `garminFitnessAge` `{value, age}`, and `recovery` has `intensityMinutes` and `intensityGoal`: this week so far, from the first day of Garmin's week, a vigorous minute counted twice as Garmin does; each of `recovery.weeks` has its `intensityMinutes`, Monday to Sunday.
- Attribution (Phase 7): list items carry `device` (maker, product, software, from the FIT file) beside `source`. There is no `attribution` field: `garminAttribution(source, device)` in shared-contracts gives "Garmin Forerunner 965", or "Garmin" with no model, for anything Garmin sent or a Garmin device recorded. `GET /progress` and `GET /coach/snapshot` say `garminSourced: true` when any activity behind their numbers is Garmin's; the export's activity files carry `attribution`. Why: [04-garmin-integration.md](04-garmin-integration.md) §4.7.
- `GET /me/records`: fastest 1 km, 1 mile, 5 km, 10 km, half and full marathon (elapsed time) and the longest run, from runs measured outdoors with GPS. On a treadmill, or with no GPS, the distance is the watch's guess, so those runs hold no record, get no rank, and don't count towards the VO2max estimate or the predictions. Each outdoor run's detail also ranks its best efforts (`prRank` 1-3).

## 3.4 Sync (mobile cache)

| Method | Path | Notes |
|---|---|---|
| GET | `/sync/changes?since=<seq>&limit=500` | `{ changes:[{entityType, id, op: UPSERT|DELETE, data?}], nextSince, hasMore }` |
| PUT | `/me/push-devices` | `{platform: ANDROID|IOS, token}`: this phone gets silent "refresh" pushes (Phase 7) |

**As built (Phase 2):** activities only so far (`entityType: ACTIVITY`). The payload field is `activity` (the list item, `ActivitySummaryDto`), not a generic `data`. `limit` is 1-1000.

- Every change to an activity takes the next value of one global sequence (`change_seq`). Writes for one user are serialized with a transaction-scoped advisory lock, so a change can never commit behind a `nextSince` that a device has already seen.
- `since=0` (a new device) leaves out deleted activities. A later page may send a `DELETE` for something the device never had; the device ignores it.
- `nextSince` is the last change's sequence number, or `since` when nothing changed. The device stores it after applying the page.

**Push (Phase 7, as built).** A push only says "refresh": the data `{"type": "sync"}`, nothing shown, no sound. The app then calls `/sync/changes` as it does on opening.
- When: after an activity is imported or deleted. Changes within 30 seconds go out as one push, and a person gets at most one per 20 minutes; Apple asks for no more than two or three background pushes an hour.
- Android: an FCM v1 data message with `collapse_key: "sync"` and a day's time to live. iOS: an APNs background notification (`apns-push-type: background`, priority 5, `content-available: 1`), expiring after a day.
- An address Firebase calls `UNREGISTERED` (404), or Apple calls gone (410, `BadDeviceToken`, `DeviceTokenNotForTopic`), is deleted. One not registered again for 60 days gets no more pushes and is deleted. An account keeps its 10 most recent phones.
- Signing out stops them: `POST /auth/logout` takes the phone's `pushToken` alongside the refresh token, as the app no longer has an access token by then. Only an address of that account is removed.
- Each platform is off until the server has its keys (`fitplatform.push.*`); while off, `PUT` answers `204` and keeps nothing.
- The pacing is per server process and in memory: a push lost to a restart is made up when the app next opens.

## 3.5 Integrations (Garmin)

| Method | Path | Notes |
|---|---|---|
| GET | `/integrations` | `[{provider, status, accessTier, grantedScopes, lastSuccessfulSyncAt, lastError, capabilities:{activityImport, workoutPublish}}]` |
| POST | `/integrations/garmin/connect` | → `{authorizeUrl}`. The backend creates the PKCE state; the app opens the URL in ASWebAuthenticationSession / Custom Tabs. |
| GET | `/integrations/garmin/callback?code=&state=` | **Browser redirect target, not called by the app.** Exchanges the code and redirects to `app://integrations/garmin?result=ok|error`. |
| DELETE | `/integrations/garmin` | Calls Garmin's deregistration, wipes tokens, keeps imported data unless `?purge=true` |
| GET | `/integrations/garmin/history?cursor=` | `synchronization_history` entries |
| POST | `/integrations/garmin/history/{id}/retry` | Re-enqueues a failed retryable job (idempotent) |
| POST | `/integrations/garmin/key` | `{apiKey}` → `IntegrationDto`. The owner's Personal API key, given in the app: checked with Garmin, then kept encrypted (`V21`). `400 GARMIN_KEY_REFUSED`, `502 GARMIN_UNAVAILABLE` |
| POST | `/integrations/garmin/sync` | Personal key only: checks Garmin for new activities now |

**Garmin → us webhooks** (public, not under JWT auth): `POST /webhooks/garmin/{eventType}`, with `eventType` covering activities, activity details, activity files, user metrics, deregistrations and permission changes. The handler writes `inbound_event` (dedup key from the payload), returns 200 within milliseconds and processes asynchronously. Authenticity checks: unguessable path secret, a payload `userId` that must map to a connected integration, a consumer key match, and any signature or IP list Garmin documents.

**As built (Phase 3, `V9` and `V11`):** the first four rows and `sync`, checked against stand-ins that answer as RFC 6749 and Garmin's Personal API documentation describe, not yet against Garmin.
- **With a Personal API key** there is no sign-in page. Only the server's owner can give one (`takesKey`), and it is used for them alone; their account is `CONNECTED` from the start, with `capabilities.activityImport: true`, `lastSuccessfulSyncAt`, and `lastError` while something is wrong. `connect`, after a disconnect or a refused key, checks the key and answers with the app's own link and the result.
- `POST /integrations/garmin/sync` → `{checked, imported}`: imports the newest activities for up to about 15 seconds. `checked` is false when not connected or when Garmin can't be asked right now.
- `GET /integrations` also says whether this server is `configured` with Garmin's keys, and when you connected (`connectedAt`). Statuses are `NOT_CONNECTED`, `CONNECTED`, `NEEDS_REAUTH` (a refused token refresh) and `REVOKED_BY_USER`. With OAuth, `capabilities` are both `false` until that tier's API client exists.
- `POST /integrations/garmin/connect` answers `503 GARMIN_NOT_CONFIGURED` on a server without Garmin's keys.
- The callback sends the browser to `fitplatform://integrations/garmin?result=connected`, or `?result=error&reason=` with `denied`, `expired` (an unknown, used or 10-minute-old `state`), `exchange_failed`, `provider_error` or `not_configured`.
- `DELETE /integrations/garmin` forgets the tokens and keeps imported activities. Calling Garmin's deregistration, `?purge=true`, the history, retry and the webhooks come with Starter access.

## 3.5.1 intervals.icu (planned workouts to Garmin, `V15`)

| Method | Path | Notes |
|---|---|---|
| GET | `/integrations/intervals` | → `{available, connected, keyRefused, athleteName, connectedAt, lastSentAt, upcoming, notSendable, lastError}` |
| POST | `/integrations/intervals/connect` | Body `{apiKey}`: the personal API key from intervals.icu's Developer Settings. Checks it, keeps it encrypted, sends the coming workouts, then answers like GET. No `Idempotency-Key`: the body carries a key. |
| DELETE | `/integrations/intervals` | Takes the coming workouts off intervals.icu (best effort) and forgets the key. 204. |

- Not part of `GET /integrations`, so an older app never meets an unknown provider.
- `available` is false on a server without `TOKEN_ENCRYPTION_KEY`; `connect` then answers `503 INTERVALS_NOT_CONFIGURED`.
- A key intervals.icu refuses: `400 INTERVALS_KEY_REFUSED`, and nothing is kept. intervals.icu not answering: `502 INTERVALS_UNAVAILABLE`. A key with spaces or other odd characters: `400 VALIDATION_FAILED` on `apiKey`.
- **Sending:** every minute the server checks for changed workouts, and at least once an hour. Planned workouts from today to a year ahead go as FIT files with `external_id` = the workout's id (`POST /api/v1/athlete/0/events/bulk?upsert=true`); only changed ones are sent again. Workouts no longer planned (deleted, skipped, moved before today, done) are taken off (`PUT …/events/bulk-delete`). Workouts the watch can't follow count as `notSendable`.
- **Errors:** on a 429 the server waits as long as intervals.icu asks, at least a minute; on other failures it waits 2, 4, 8 … up to 60 minutes. When intervals.icu refuses the key later, sending stops, `keyRefused` is true, and the app asks to connect again.
- **As built:** checked against a stand-in that answers as [intervals.icu's API documentation](https://intervals.icu/api/v1/docs) describes, not yet against intervals.icu.

## 3.6 Training plans and calendar

| Method | Path | Notes |
|---|---|---|
| POST | `/plans/drafts` | Body: goal + fitness inputs → 202 `{draftId}`. The coach generates asynchronously. |
| GET | `/plans/drafts/{id}` | Status + generated plan (weeks + workouts) + rationale + warnings |
| POST | `/plans/drafts/{id}/approve` | Creates the ACTIVE plan and enqueues Garmin publishing for the publish window |
| GET | `/plans`, `/plans/{id}` | Plan with weeks and planned vs completed totals |
| POST | `/plans/{id}/pause` · `/resume` | Pause unpublishes future Garmin workouts; resume shifts the remaining schedule and republishes |
| DELETE | `/plans/{id}` | Abandon: future workouts are removed here and on Garmin |
| GET | `/calendar?from=2026-12-08&to=2027-01-04` | Days with scheduled workouts, rest days, completed activities, weekly volume (planned vs actual), plan phase |
| POST | `/scheduled-workouts` | Ad-hoc workout on a date |
| PATCH | `/scheduled-workouts/{id}` | Move (`scheduledOn`) or edit `definition` → triggers a Garmin sync job |
| POST | `/scheduled-workouts/{id}/skip` | Status SKIPPED; removed from the Garmin calendar |
| POST | `/scheduled-workouts/{id}/replace` | `{definition}` or `{templateId}`; old → REPLACED |
| DELETE | `/scheduled-workouts/{id}` | |
| GET | `/scheduled-workouts/{id}/comparison` | Planned steps vs actual laps: per-step target, actual, and in-range % |
| GET | `/scheduled-workouts/{id}/sync` | `{provider:"GARMIN", state, externalWorkoutId, unsupportedReasons, lastError}` |
| POST | `/scheduled-workouts/{id}/sync/retry` | |

**As built (Phase 4):** the deterministic plan generator makes plans; the coach (Phase 6) and Garmin publishing (Phase 5) come later. DTOs in `shared-contracts/api/plan`.

| Method | Path | As built |
|---|---|---|
| POST | `/plans/drafts` | 201 with the whole draft: generated before the response, so there is no draft id to poll. Inputs left out come from the profile (rest days) or are measured from the last 4 weeks of runs (weekly time, longest run). The `inputs` returned say where each came from. Without a race a plan has a `focus`, and any plan but a first 5K takes `wishes` (see **Purposes and wishes**). |
| GET | `/plans`, `/plans/{id}` | Drafts are plans with status `DRAFT`; there is no separate `/plans/drafts/{id}`. A plan has every calendar week from the Monday of its first day to its last day. Each week has its workouts and the planned (estimated) and actual (measured, running only) volume. |
| POST | `/plans/{id}/approve` | Was `/plans/drafts/{id}/approve`. Deletes the other drafts. `409 PLAN_ALREADY_ACTIVE` while another plan is active or paused; `409 INVALID_STATE` for a plan that is not a draft, or a draft whose first day has passed. |
| POST | `/plans/{id}/pause` · `/resume` | A race plan keeps its race day: the workouts while it was paused were missed. A general-fitness plan moves the weeks that had not started when it was paused to the first Monday from today; the weeks between have no phase. |
| DELETE | `/plans/{id}` | Deletes a draft. Abandons an active or paused plan: its planned workouts from today on are removed. |
| POST | `/plans/{id}/reshape` | Builds the weeks from the next Monday on anew (from today's while nothing was run yet), starting from what you run now: with other days, or other `wishes`. What is left out stays, and so do the race, the last day, the phases and everything done. `409 INVALID_STATE` unless the plan is active, during a break, when no week is left, and for a first 5K. |
| PUT | `/plans/{id}/strength` | Body `{perWeek}`, 0 to 2: plans strength anew from today on, around the runs as they are. These workouts have the plan's id and sport `STRENGTH`, but no `role`, and don't count in the planned volume. `409 INVALID_STATE` unless a draft or active. New plans take `strengthPerWeek`. |
| GET | `/me/running-zones` | Your heart rate zones (Garmin's, or shares of your max) and the easy, tempo and interval paces your runs of the last six weeks show; `paces` is null when they don't. `habits`: how you ran in the last four weeks (time a week, longest run, runs a week, the days), to fill in a new plan; null without a run |
| GET | `/plan-length?goal=&targetTimeSeconds=` | How many weeks to train for a race, estimated from your recent runs, and why (`USUAL`, `VOLUME`, `TARGET`, `TOO_FAR`, `UNKNOWN_LEVEL`). Where a race day starts, not a limit. |
| DELETE | `/plan-history/{id}` | Deletes a plan that is over, for good, with its workouts; the runs stay. `409 INVALID_STATE` before it has ended. |
| GET | `/plan-advice` | What the active plan suggests changing now, from fixed rules (`PlanAdvisor`): an easier today after a rough night, a missed session moved or let go, new tempo and interval paces. With `?reshape=true`, for apps that know them, also a plan built anew: to fit two weeks in which much less was run than planned, or easier or harder after how the hard runs felt. Null when there is no reason; with it the current or coming break. Asking changes nothing. |
| POST | `/plan-advice/accept` · `/decline` | Body: the suggestion's `id`. `409 INVALID_STATE` when it is no longer what is suggested. A declined one isn't asked again. |
| POST | `/plan-breaks` | `SICK` or `AWAY`, up to 28 days, before the race: skips those days' workouts and eases the way back. One at a time. |
| DELETE | `/plan-breaks/{id}` | Back early, or a coming break cancelled: from today on, what the break changed and nobody has changed since is put back. |
| GET | `/calendar?from&to` | Whole weeks covering `from` to `to` (at most 100 days apart). Each day has its workouts, its activities (on their own local date) and whether it is a rest day of the current plan. Each week has its plan phase and planned and actual volume. |
| POST | `/scheduled-workouts` | A workout of your own, today or later. |
| GET · PATCH | `/scheduled-workouts/{id}` | PATCH moves it (`scheduledOn`), changes its `definition`, or both, with `If-Match`. Only planned workouts change, to today or later and within their plan's dates. A plan's race stays on the race day. |
| POST | `/scheduled-workouts/{id}/skip` · `/unskip` | Unskip is new: it takes a skip back. |
| PUT | `/scheduled-workouts/{id}/feeling` | Body `{feeling}`: `EASY`, `RIGHT`, `HARD`, or null to take it back. `409 INVALID_STATE` unless completed; gone when the run is unmatched. |
| POST | `/scheduled-workouts/{id}/match` | New. Body `{activityId}`: completes the workout with a run of yours, of the same sport, within 7 days of the workout. `409 ALREADY_MATCHED` when that run completes another workout. |
| POST | `/scheduled-workouts/{id}/unmatch` | New. Planned again, and that run is not suggested for it again. |
| POST | `/scheduled-workouts/{id}/decline` | New. Body `{activityId}`: "that was not this workout", so it is not suggested again. |
| GET | `/scheduled-workouts/{id}/comparison` | Planned steps against what was done, worked out when it was matched: how the steps were lined up, each step's measured values, whether it was done, time on target, repeats done. `409` until it is matched. |
| GET | `/scheduled-workouts/{id}/fit` | New. The workout as a FIT workout file for a Garmin watch (`application/vnd.ant.fit`). `400` for what such a file can't hold: a swim step with a target. |
| DELETE | `/scheduled-workouts/{id}` | Not a plan's race: abandon the plan instead. |

- **Matching:** a workout read anywhere carries `matchedBy`, a `compliance` summary once completed, and, while planned up to tomorrow, `suggestedActivityId`: the run it most likely was, to ask about. Runs are matched on import when they clearly fit ([§4.5](04-garmin-integration.md#45-planned-vs-actual-matching)).
- **Not built yet:** `replace` (PATCH edits the definition; templates come later) and `sync` (Phase 5).
- **Versions and times:** workouts have an `ETag`/`If-Match` version like the profile. Plan actions (approve, pause, resume, abandon) check the plan's status instead. Dates are the user's local days, in the profile's time zone.
- **Ended plans:** a plan past its last day reads as `COMPLETED` straight away. A paused general-fitness plan does not, because resuming moves its end.
- **Estimates:** all estimates are calculated. When a plan has paces, its zone paces are estimated from them: zone 2 is your easy pace, zone 1 thirty seconds slower, zone 3 between easy and tempo, zone 4 tempo, zone 5 intervals. They only turn time into distance, for the plan's workouts and for workouts you add while it is current. (Plans from older apps, made from a recent result, have zone paces from the Daniels–Gilbert equations.)
- **Paces:** `CreatePlanDraftRequest.paces` holds the easy, tempo and interval paces you pick (2:30 to 15:00 a km, intervals fastest, then tempo, then easy). Easy and long runs aim at the easy pace (±15 s), tempo and intervals at theirs (±5 s). Without paces every session goes by heart-rate zone. Race pace comes only from a target time: the app predicts no race times.
- **Purposes and wishes:** `focus` is what a plan without a race is for: `VO2MAX`, `SPEED`, `ENDURANCE`, `FITNESS`, `MAINTAIN` or `COMEBACK` (which needs `away` and `usualWeeklySeconds`). `wishes` are how hard (`EASIER`, `BALANCED`, `HARDER`), the weak spot (`SPEED`, `DISTANCE`), whether there are `hills`, whether something `hurts`, and the most time for any run but the long one. What each changes, and why: [the design](superpowers/specs/2026-12-24-plans-that-fit-design.md). Left out, a plan is built as before.

### Workout definition (shared, platform-independent)

The brief's example, *10 min warm-up · 6 × (1 km @ 4:20/km, 2 min recovery) · 10 min cool-down*:

```json
{
  "schemaVersion": 1,
  "sport": "RUNNING",
  "name": "6×1 km @ 4:20",
  "steps": [
    { "type": "STEP", "intent": "WARMUP",
      "duration": { "type": "TIME", "seconds": 600 },
      "target": { "type": "HEART_RATE_ZONE", "zone": 2 } },
    { "type": "REPEAT", "count": 6, "steps": [
      { "type": "STEP", "intent": "ACTIVE",
        "duration": { "type": "DISTANCE", "meters": 1000 },
        "target": { "type": "PACE", "secondsPerKm": 260, "toleranceSeconds": 5 } },
      { "type": "STEP", "intent": "RECOVERY",
        "duration": { "type": "TIME", "seconds": 120 },
        "target": { "type": "OPEN" } }
    ]},
    { "type": "STEP", "intent": "COOLDOWN",
      "duration": { "type": "TIME", "seconds": 600 },
      "target": { "type": "OPEN" } }
  ]
}
```

Intents: `WARMUP, ACTIVE, RECOVERY, REST, COOLDOWN, OTHER`. Durations: `TIME, DISTANCE, LAP_BUTTON, HR_BELOW, HR_ABOVE, REPS` (strength). Targets: `OPEN, PACE (range), SPEED (range), HEART_RATE (bpm range), HEART_RATE_ZONE, CADENCE, POWER`. The shared validator rejects impossible combinations, such as a pace target on a strength set or a nested repeat deeper than the configured limit.

**As built (Phase 4):** `shared-contracts/workout`, used by the backend and both apps.
- **Format:** exactly the JSON above. A missing `target` means `OPEN`; a step may also carry `notes`. Other shapes: `PACE {secondsPerKm, toleranceSeconds}` (the range is the pace ± the tolerance), `SPEED {minMps, maxMps}`, `HEART_RATE {minBpm, maxBpm}`, `HEART_RATE_ZONE {zone}`, `CADENCE {min, max}`, `POWER {minWatts, maxWatts}`, and durations `TIME {seconds}`, `DISTANCE {meters}`, `LAP_BUTTON`, `HR_BELOW/HR_ABOVE {bpm}`, `REPS {count}`. Heart-rate zones 1–5 are 50–60 … 90–100 % of max HR, the zones of the Edwards load calculated for activities.
- **`WorkoutValidation`:** returns field errors with paths such as `steps[1].steps[0].target`. Limits: repeats nest 2 deep and run 2–99 times, at most 50 steps as written and 400 once repeats are expanded, steps up to 12 h or 300 km. Reps are for strength only; pace, speed and cadence targets are not for strength; power targets are for running, cycling and other. Multisport is planned as one workout per sport. A newer `schemaVersion` is reported on its own ("update the app").
- **`WorkoutEstimator`:** duration, distance and load (Edwards, minutes × zone) for a workout, given the athlete's pace in each zone and max HR. A value it cannot work out is null with the reason (a lap-button step, no zone paces, no max HR, a work step with no target); nothing is guessed. Steps without a target are assumed easy by intent (warm-up and cool-down zone 2, recovery zone 1, rest standing).
- **`WorkoutText`:** the workout as text in the user's units, as one line (`10 min warm-up, HR zone 2 · 6 × (1 km @ 4:15–4:25/km, 2 min recovery) · 10 min cool-down`) or as indented rows for a list.

## 3.7 Coach

| Method | Path | Notes |
|---|---|---|
| GET | `/coach/snapshot` | The athlete snapshot the coach sees, each field tagged MEASURED / CALCULATED / MISSING. Shown in the app for transparency. |
| POST | `/coach/conversations/{id}/messages` | Chat. Answers can propose plan changes as structured `proposals[]`, applied only via `/coach/proposals/{id}/apply`. |
| POST | `/coach/adaptations/run` | Weekly adaptive review (also runs on a schedule) → proposals |
| POST | `/coach/proposals/{id}/apply` · `/dismiss` | |

**As built (Phase 6, snapshot).** `GET /coach/snapshot` returns `AthleteSnapshotDto` (`shared-contracts/api/coach`). Each number is a `SnapshotFact` `{value, provenance, method, note, activityIds}`: `provenance` is `MEASURED`, `CALCULATED` (`method` names the calculation, e.g. `daniels-gilbert`, `exponential-average-42d-7d`, `zone-2-runs-average`), `USER_ENTERED` or `MISSING` (no `value`; `note` says why). The unit is in the field name (`secondsPerKm`, `meters`, `bpm`). `missing[]` lists each missing fact as `{path, reason}`, e.g. `heart.maxHr`. A week without runs has no pace, and that is not listed. Conversations come with the model.

**As built (Phase 6, review and proposals).** `POST /coach/adaptations/run` runs the weekly review now. It returns a `CoachProposalDto`: `status` (`PENDING`, `APPLIED`, `DISMISSED`, `STALE` with `staleReason`, or `NOTE` when nothing is to change), `summary`, `changes[]` (`{change, before, estimate}`, where `change` is `MOVE` / `REPLACE` / `SKIP` / `ADD` with a `reason`), `citations[]` (`{path, fact}` as they were), `unknowns[]` (`{path, reason}`), `basedOn`, `model` and `promptVersion`. `GET /coach/proposals` lists the latest 20. `POST /coach/proposals/{id}/apply` and `/dismiss` act on a `PENDING` one; apply is all or nothing and answers `409` when the proposal went stale. Errors: `503 COACH_NOT_CONNECTED` (no model set up), `502 COACH_UNAVAILABLE` (the model failed, or no answer kept the rules), `429 RATE_LIMITED` with `Retry-After`. The rules are in docs/05, Phase 6.

## 3.8 Analytics

| Method | Path | Notes |
|---|---|---|
| GET | `/analytics/volume?granularity=WEEK|MONTH&from=&to=&sport=` | Distance, time, load, sessions |
| GET | `/analytics/trends?metric=PACE_AT_HR|AVG_PACE|AVG_HR|VO2MAX|LOAD_CTL_ATL_TSB&from=&to=` | Points with source |
| GET | `/analytics/records?sport=RUNNING` | PRs + longest run |
| GET | `/analytics/race-predictions` | Each prediction states its method and inputs |
| GET | `/analytics/consistency?weeks=12` | Planned vs completed, streaks |
| GET | `/home` | Aggregated dashboard: today's workout, week progress, last activity, load status, sync status |
