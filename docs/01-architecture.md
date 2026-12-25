# 1. Architecture, technology choices and module boundaries

Status: **proposal, awaiting approval**. Nothing here is implemented yet.

## 1.1 System overview

```
 ┌──────────────── Mobile (one KMP codebase) ────────────────┐
 │  androidApp (thin shell)        iosApp (thin Xcode shell)  │
 │        └──────────── mobile/shared ───────────┘            │
 │  Compose UI · ViewModels · use cases · SQLDelight cache    │
 │  sync engine · Ktor client · native bridges (auth, files)  │
 └───────────────────────────┬────────────────────────────────┘
                             │ HTTPS, JSON, /api/v1 (JWT)
 ┌───────────────────────────▼────────────────────────────────┐
 │              Backend: Spring Boot modular monolith          │
 │ identity · profile · activities · ingestion(FIT) · training │
 │ calendar · garmin · sync(jobs/outbox) · analytics           │
 └──────┬──────────────┬───────────────┬───────────────────────┘
        │              │               │
   PostgreSQL     S3-compatible     Garmin APIs
  (source of     object storage   (push webhooks
    truth)      (raw FIT files)    + REST calls)
```

Principles:

- **Backend is the source of truth.** Mobile holds a cache plus a queue of pending changes. Garmin sync and workout publishing run only on the backend, so the app never needs to be open.
- **All third-party credentials stay on the backend:** Garmin client secret and Garmin user tokens (encrypted at rest).
- **Modular monolith first.** One deployable with enforced module boundaries (Spring Modulith once the backend has several modules; plain packages until then). A message broker can come later; Postgres-backed jobs are enough for now and are easier to make idempotent.
- **Kotlin end to end.** API DTOs and the workout model live in one Kotlin Multiplatform module that both the backend (JVM) and the apps (Android/iOS) compile against. A contract change breaks the build on both sides instead of at runtime.

## 1.2 Technology choices

| Area | Choice | Why |
|---|---|---|
| Mobile | Kotlin Multiplatform + **Compose Multiplatform** (Kotlin 2.5, Compose MP 1.13 as built; Compose for iOS has been stable since 1.8.0) | One UI and logic codebase. Native bridges only where an SDK is platform-only. Current AndroidX Compose needs `compileSdk` 37.2 (`targetSdk` stays 36). |
| Mobile architecture | Clean Architecture (domain / data / presentation), MVVM, `StateFlow` UI state, unidirectional events | As requested. ViewModels come from `androidx.lifecycle` multiplatform. |
| DI | **Koin** | Works in common code on both platforms, with no annotation processing on iOS. |
| Networking | **Ktor client** (OkHttp engine on Android, Darwin on iOS) + kotlinx.serialization | Standard KMP stack. Shares serializers with the backend. |
| Local DB | **SQLDelight** | Typed SQL, reactive `Flow` queries, native drivers on both platforms. |
| Navigation | Compose Multiplatform navigation (type-safe routes) | Official, works on both platforms. |
| Charts | Vico (has a Compose Multiplatform artifact), with custom `Canvas` charts as fallback | Pace, HR and elevation charts need zoom and scrub. Confirm Vico's KMP maturity in Phase 2 before committing. |
| Maps | **MapLibre** (`maplibre-compose`) with the app's own style; tiles from the app's server, and from **VersaTiles** where it has none | Chosen 13 Dec 2026 over Mapbox: open source, and the tiles need no account, key or billing (OpenStreetMap data). One Compose map in shared code for Android and iOS, no Swift glue. The app asks its own server for every tile (`MapStyle`, `/map/streets/…`): the server has the part of the world `infra/map/build.py` cut out, and sends the phone on to VersaTiles for the rest, since the public service promises no uptime. Since 24 Dec 2026 the tiles are in the Shortbread layout, so only OpenStreetMap has to be named: a line that fades after five seconds, once each time the app starts, then an "i" on maps one can move and Licences in Settings. Pictures and videos that leave the app keep it. Until the map has loaded (offline and never viewed, or the service down) the route is drawn on a plain `Canvas`; MapLibre keeps about 50 MB of viewed tiles for offline use. **List thumbnails are drawn with Compose `Canvas` from a simplified polyline**: no map API calls, works offline. |
| Weather | The American weather service's model (**GFS**), read by the server ([Forecasts.kt](../backend/src/main/kotlin/io/fitplatform/backend/weather/Forecasts.kt)) | Chosen 24 Dec 2026 over Open-Meteo: public domain, so it needs no credit beside it and no paid plan. Every six hours the server reads the few fields the app shows, for the whole world, and keeps them on its disk (about 1.5 GB, `WEATHER_DIR`; empty: no weather). The grid is a quarter of a degree, some 25 km, so hills and single showers are only roughly there. No outside service is told where anyone runs. |
| Secure storage | Android: AES-256-GCM with a non-exportable Android Keystore key (Jetpack `EncryptedSharedPreferences` is deprecated). iOS: Keychain. Behind a `TokenStore` interface. | Holds the session tokens. |
| Backend | Kotlin, **Spring Boot 4.2** (Spring Framework 7.1, Spring Security 7.2), Java 21, virtual threads; repeated jobs on four threads of their own (`ScheduleConfig`), so a long one holds up no other | As requested. Spring Modulith is deferred until there are several backend modules (Phase 2); until then modules are packages (`identity`, `profile`, `idempotency`). |
| Database | **PostgreSQL** (developed against 18), Flyway migrations, Spring `JdbcClient` with hand-written SQL | Relational core with JSONB for the workout definition. Plain SQL keeps queries explicit and avoids JPA lazy-loading problems with large activity data; jOOQ can be added later if query building gets heavy. |
| Jobs / events | Transactional **outbox** + `sync_job` table polled with `SELECT … FOR UPDATE SKIP LOCKED` | Exactly-once effect through idempotency keys. Retries with backoff, visible in the database, easy to test. No broker to run. |
| Object storage | S3 API (**SeaweedFS** locally; in production any S3-compatible service: AWS S3, Cloudflare R2, Backblaze B2) | Raw FIT files are kept forever, so activities can be re-parsed when the parser improves. *As built:* a `BlobStore` interface with two stores chosen by `STORAGE_TYPE`: the local disk (default, one server) and S3 (AWS SDK, path-style for self-hosted servers), which checks its bucket at startup. *Changed 13 Dec 2026:* SeaweedFS instead of MinIO, whose free edition was archived in 2026 with no more builds or fixes. The production provider is still open; choosing it changes only settings. |
| FIT parsing | **Garmin FIT SDK (Java)** | Official and complete, including developer fields. Maven `com.garmin:fit` 21.223.0, under Garmin's FIT Protocol License Agreement (github.com/garmin/fit-java-sdk/blob/main/LICENSE.txt). |
| Auth (our users) | Spring Security: Argon2id passwords, 15-min JWT access token, rotating refresh token stored hashed. Sign in with Apple/Google later. | Simple and secure. *As built:* signing out or a new password ends the access token too (its `sid` is the session). One address gets 40 sign-ins, sign-ups and codes in ten minutes; one account 20 wrong passwords in ten minutes (signing in, changing it, deleting the account), counted apart for each phone it was signed in on before (`deviceKey`), so that a stranger's guesses keep nobody out, 600 requests a minute and 5 exports in ten minutes. A request that isn't an upload holds at most 1 MB, and large imports are read one at a time. Note: App Store rules require Sign in with Apple if Google sign-in is offered. |
| Push to devices | FCM (Android) + APNs (iOS), silent "data changed" pushes | Phase 3 works without them (delta sync on app open and pull-to-refresh); pushes added in Phase 7. |
| Tests | Backend: JUnit 5 + Spring MockMvc against a real **embedded PostgreSQL** (zonky; no Docker needed), WireMock from Phase 3. Mobile: `kotlin.test`, Turbine, Ktor `MockEngine`, in-memory SQLDelight driver. UI smoke tests: the real app driven like a user (Compose UI test on an Android emulator, XCUITest on an iOS simulator) against the real backend with test data (`:backend:uiTestServer`), in CI on every change | Embedded Postgres runs the same Flyway migrations as production and works on any dev machine and CI runner. Testcontainers can be added when MinIO arrives. |
| CI | GitHub Actions: Linux for backend + Android, **macOS runner for iOS** compile and simulator tests | iOS cannot be built on Windows (see §1.5). |

## 1.3 Repository layout (one Gradle monorepo)

```
build-logic/                 Gradle convention plugins (KMP, Android, Spring, detekt/ktlint)
shared-contracts/            KMP module: jvm + android + iOS targets
  ├─ api/                    request/response DTOs (kotlinx.serialization)
  ├─ workout/                WorkoutDefinition model, validator, estimator (duration/distance/load)
  └─ units/                  pace/speed/distance conversions, zones
backend/
  ├─ app/                    Spring Boot entry point, config, security
  └─ modules/                identity, profile, activities, ingestion, training,
                             calendar, garmin, sync, analytics
mobile/
  ├─ shared/
  │   ├─ core/               Result, dispatchers, clock, logging
  │   ├─ domain/             entities, repository interfaces, use cases
  │   ├─ data/               Ktor API, SQLDelight DB, repositories, sync engine
  │   ├─ designsystem/       the look, lettering, charts, pickers, and the pieces of the town
  │   └─ feature/            calendar (Plan, the first page), town, activities, friends (People), progress (You), profile
  ├─ androidApp/
  └─ iosApp/                 Xcode project, Swift glue (auth session)
infra/                       docker-compose (postgres, seaweedfs), later IaC
docs/
```

**As built in Phase 1** (the layout above is the target; it grows into it phase by phase):

```
shared-contracts/            api/ (auth, profile, error), validation/, units/
backend/                     single Gradle module; packages identity, profile, idempotency, common, config
mobile/domain/               models, repository interfaces, use cases (KMP)
mobile/data/                 Ktor API, SQLDelight cache, session/token storage, repositories (KMP)
mobile/designsystem/         theme, icons, components (KMP + Compose)
mobile/shared/               ViewModels, screens, navigation, Koin wiring; the iOS "Shared" framework
mobile/androidApp/           Android application shell
mobile/iosApp/               XcodeGen spec + SwiftUI host for the shared UI
infra/                       docker-compose with Postgres and SeaweedFS (S3); the backend's image is backend/Dockerfile
```

There is no `build-logic/` yet: the version catalog (`gradle/libs.versions.toml`) covers the shared settings, and convention plugins plus ktlint/detekt come in when module count makes the duplication worth it (Phase 2).

## 1.4 Module boundaries and dependency rules

**Mobile**

```
feature/*  ──►  domain  ◄──  data
   │              ▲            │
   └──► designsystem   core ◄──┘        shared-contracts ◄── data
```

- `domain` is pure Kotlin. It doesn't depend on Ktor, SQLDelight or Compose.
- `feature/*` modules depend only on `domain` and `designsystem`. They never import each other; cross-feature navigation goes through route types declared in a small `navigation` contract.
- `data` maps `shared-contracts` DTOs to domain entities. DTOs never reach the UI.
- Platform-specific code (`expect/actual` or an injected interface): web auth session (ASWebAuthenticationSession / Custom Tabs), secure storage, push token, file picker for FIT import.

**Backend**

| Module | Owns | May call |
|---|---|---|
| identity | users, credentials, tokens | — |
| profile | profile, zones, preferences, timezone | identity |
| ingestion | FIT parsing, normalization, dedup | activities (via API), storage |
| activities | Activity, laps, streams, PRs | — |
| garmin | OAuth connection, webhooks, Garmin REST client, workout converter | ingestion, training (read), sync |
| training | plans, weeks, scheduled workouts, workout definitions | profile |
| calendar | calendar read model, planned vs actual matching | training, activities |
| sync | outbox, job runner, retry policy, sync history | — (others publish to it) |
| analytics | volume, trends, load, predictions | activities |

Modules talk through published interfaces and domain events (`ActivityImported`, `ScheduledWorkoutChanged`, `PlanApproved`, …) written to the outbox in the same transaction as the state change.

## 1.5 Constraints you need to know about now

1. **iOS needs a Mac.** You're on Windows. The shared Kotlin code and the Android app can be fully developed and tested here, but compiling the iOS app requires Xcode on macOS. Options: (a) a Mac you own (simplest for running on a simulator or iPhone), (b) GitHub Actions macOS runners for compile and simulator tests, about 10× the cost of Linux minutes, (c) a cloud Mac. Installing on a real iPhone or using TestFlight also needs an Apple Developer account. **I cannot verify the iOS build from this machine;** every phase's iOS check will run in macOS CI or on your Mac.
2. **Garmin's Training API needs approved business access.** This is the biggest risk to the core goal. See [04-garmin-integration.md](04-garmin-integration.md) §4.1.
3. **The backend needs a public HTTPS URL** for Garmin push notifications. Locally this means a tunnel (Cloudflare Tunnel or ngrok); later, a hosted environment.

## 1.6 Text and languages

The app's text lives in `mobile/shared/src/commonMain/composeResources/values/`, in English, and reaches screens through Compose Multiplatform resources: `stringResource(Res.string.sign_in)`. The generated `Res` class is internal to `:mobile:shared`. There are two files:
- `strings.xml` holds the screens' words;
- `formats.xml` holds numbers, units, dates and the names of things (sports, plan phases, record distances).

- **A new language** is a `values-<code>` folder beside it (`values-de`, `values-sq`) with its own `strings.xml` and `formats.xml`, using the same names. Any string it leaves out shows in English. Android and iOS pick the language from the phone's settings. There are German (`de`) and Albanian (`sq`), written without a native reader so far. The permissions' text and the widget's are beside each app (`res/values-…`, `….lproj/InfoPlist.strings`), and a new language also goes in `CFBundleLocalizations`. During a run the voice speaks `voice_language`; where the phone has none for it, an Italian one reads.
- **Placeholders** are numbered (`%1$s`, `%1$d`), so a translation can move them. They are the only formatting: a percent sign is written as it is (`50 %`), not doubled, since `%%` would show as two. `TranslationsTest` (`:mobile:shared`, host tests) fails if a translation names a string the English lacks or changes its placeholders, or if two English files use the same name.
- **Numbers with decimals** reach a pattern as text written with a ".", and `UiText.Number` swaps in the language's `decimal_point` ("5,20 km"). Dates are patterns too (`date_weekday_day_month`: "%1$s %2$d %3$s"), so a language can put the day first or last.
- **Test tags stay English.** The UI tests find elements by test tags, which never come from these files, so the tests run in any language. A tab, for example, has a translatable title and a fixed key for its tag (`tab-Today`).

**How far it goes.** Moved: every screen, and what the format objects build (`ActivityFormat`, `ProgressFormat`, `TrainingFormat`, `Dates`), which hand back `UiText` too. What the server writes comes in English and is put in the phone's language there:
- its errors, its notes on missing numbers and the rules both check (`Validation`, `WorkoutValidation`): one list for each language, `composeResources/files/server-words/<code>.txt`, read by [ServerWords.kt](../mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/ServerWords.kt). A new sentence that people can meet is added there; `ServerWordsTest` finds those the code no longer says. One that isn't in the list shows in English;
- the names and notes of plan workouts (`PlanWords`): a new one in `WorkoutLibrary`, `FirstFiveK` or `StrengthPlanner` is added there and to `PlanWordsTest`.

Still English: a workout's steps as text (`WorkoutText`), shared with the server.

Moving a screen means:
1. Move its strings into the file.
2. Swap each literal for `stringResource`.
3. For text built in a ViewModel, hand the screen a `UiText` rather than a finished `String`. It is one of:
   - a string with its arguments (`uiText(Res.string.x, arg)`);
   - one of a `<plurals>` chosen by a count (`UiText.Counted`), for "1 file" and "2 files" (languages differ in how many forms they need);
   - text that comes finished, such as a server error (`UiText.Plain`);
   - several of these shown together (`UiText.Joined`).

   The screen calls `resolve()`, so the text is in the phone's language when it is drawn. `UiText` values compare by content, so view-model tests check which message was chosen.

   Tests that check words call `english()` (in `commonTest`), which reads the English files as `resolve()` would. The build turns `values/*.xml` into a map for it (the `englishTextForTests` task), so it runs on Android and iOS alike and can't drift from the files.

   A `UiText` put in a string template or `joinToString` compiles but shows its Kotlin name, so join with `joinedBy()` and resolve once.
