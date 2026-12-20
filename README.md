# FitPlatform

Running and training app for Android and iOS (Kotlin Multiplatform + Compose Multiplatform) with a Kotlin/Spring Boot backend. The plan covers deep Garmin integration and an AI coach; design documents are in [docs/](docs/README.md).

**Where it stands:** Phase 1 (foundation) is done: accounts, sessions, the profile, the six-tab app shell and the test/CI setup. It is verified on Android against the real backend. On iOS, CI compiles the app and runs the shared tests on the iOS simulator (all green), but the app has not yet been launched on a simulator or device. Phase 2 (activities) is under way: importing FIT files, the activity list and the activity detail screen (map, charts, splits, laps, best efforts) work on Android, also offline. Garmin sync, plans and the coach are later phases; their tabs show honest empty states, not fake data. Details: [Phase 1 status](docs/05-roadmap.md#phase-1-status-13-dec-2026), [Phase 2 status](docs/05-roadmap.md#phase-2-status-13-dec-2026).

## Repository

| Path | What |
|---|---|
| `shared-contracts/` | API DTOs, validation and unit conversions shared by backend and apps (KMP: JVM, Android, iOS) |
| `backend/` | Spring Boot 4.2 API: auth (JWT + rotating refresh tokens), profile, idempotency; Flyway migrations |
| `backend/openapi.json` | The API's OpenAPI 3.1 document, generated from the code and checked in CI |
| `mobile/domain`, `mobile/data` | Use cases and models; Ktor client, SQLDelight cache, secure token storage |
| `mobile/designsystem` | Theme (dark/light), icons, components |
| `mobile/shared` | ViewModels, screens, navigation, DI; becomes the iOS `Shared` framework |
| `mobile/androidApp`, `mobile/iosApp` | Thin platform shells |
| `infra/` | docker-compose for local Postgres |
| `.github/workflows/ci.yml` | Linux: backend, Android, the Android UI smoke test on an emulator. macOS: iOS compile, iOS simulator tests, the iOS UI smoke test on a simulator |

## Prerequisites

- **JDK 21.** Android Studio's bundled JDK works. If `java -version` shows an older version, point `JAVA_HOME` at it for the session:

  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  ```

- **Android SDK** (via Android Studio). Gradle downloads the SDK platforms it needs on first build (currently 36 and 37.2).
- **PostgreSQL 16+** for running the backend locally: either an installed server or Docker (`infra/docker-compose.yml`). The tests don't need either: they start an embedded PostgreSQL.
- **macOS + Xcode** only for the iOS app.

## Run the backend

1. Create a database. With Docker:

   ```powershell
   Copy-Item infra/.env.example infra/.env
   docker compose -f infra/docker-compose.yml --env-file infra/.env up -d
   ```

   Or with an installed PostgreSQL: create a `fitplatform` database and a user that owns it.

2. Generate a JWT signing secret (at least 32 random bytes, base64):

   ```powershell
   $b = New-Object byte[] 48; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
   ```

   On macOS/Linux: `openssl rand -base64 48`. The backend refuses to start without it.

3. Start it (migrations run automatically):

   ```powershell
   $env:DB_URL = "jdbc:postgresql://localhost:5432/fitplatform"; $env:DB_USER = "fitplatform"; $env:DB_PASSWORD = "<your password>"; $env:JWT_SECRET = "<secret from step 2>"; ./gradlew :backend:bootRun
   ```

   Check it: `http://localhost:8080/actuator/health` returns `{"status":"UP"}`.

### As a container

`backend/Dockerfile` builds the backend from source into one image (no Android SDK needed). Its settings are the same environment variables, listed in `infra/.env.example`:

```powershell
docker build -f backend/Dockerfile -t fitplatform-backend .
docker run --env-file infra/.env -p 8080:8080 -v fitplatform-data:/app/data fitplatform-backend
```

Inside a container, `localhost` is the container itself: point `DB_URL` at the database's own address (`host.docker.internal` for one on your computer). The volume keeps uploaded files when they are stored locally. CI builds the image on every change and checks that it starts and creates an account.

### Import activities from your watch

Export files from Garmin Connect (an activity's ⚙ menu → *Export Original*, or a ZIP of several). In the app, open **Activities**, tap the upload icon (or **Import file** while the list is empty) and pick the `.fit` or `.zip` file. On the emulator, copy the file over first with `adb push activity.fit /sdcard/Download/`. Tap an activity for its detail: stats, pace/heart rate/elevation/cadence charts, splits, laps and best efforts. An activity you have opened once stays readable offline.

No watch file at hand? A test writes a generated 7.3 km interval run (hills, laps, changing pace and heart rate):

```powershell
$env:FIT_DEMO_OUT = "$PWD\interval-run.fit"; .\gradlew :backend:test --tests '*FitParsingAndMetricsTest*' --rerun
```

You can also upload with the API, with an account you registered in the app:

```powershell
$token = (Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/v1/auth/login -ContentType application/json -Body (@{ email = "<your email>"; password = "<your password>" } | ConvertTo-Json)).accessToken
curl.exe -H "Authorization: Bearer $token" -F "file=@C:\path\to\activity.zip" http://localhost:8080/api/v1/activities/import
```

The answer lists each file as imported, duplicate or failed (with the reason). Uploads are limited to 100 MB, so import a full Garmin data export in parts. Original files are kept under `backend/data/blobs` (set `STORAGE_DIR` to change it). To keep them in an S3-compatible bucket instead (AWS S3, Cloudflare R2, Backblaze B2 or a self-hosted server, needed once more than one backend server runs), set `STORAGE_TYPE=s3` and the `S3_*` settings listed in `infra/.env.example`. The `docker compose` command above also starts a local S3 server (SeaweedFS) to try it with.

## Run the Android app

Start an emulator, then:

```powershell
./gradlew :mobile:androidApp:installDebug
```

The debug build talks to `http://10.0.2.2:8080/`, which is your computer as seen from the emulator. For a phone on USB, forward the port and point the build at localhost:

```powershell
adb reverse tcp:8080 tcp:8080; ./gradlew :mobile:androidApp:installDebug "-Pfitplatform.apiBaseUrl=http://localhost:8080/"
```

## Run the iOS app (macOS)

```bash
brew install xcodegen
cd mobile/iosApp && xcodegen generate && open iosApp.xcodeproj
```

Pick an iOS simulator and run. The Xcode build calls Gradle to compile the Kotlin framework (the first build takes a while). Debug builds talk to `http://localhost:8080/`, which reaches a backend running on the same Mac. Without a Mac, the `ios` job in CI does this once the project is on GitHub.

For your own iPhone with a free Apple ID, run `mobile/iosApp/install-on-iphone.sh https://<your server>/` on the Mac instead ([docs/06-your-part.md](docs/06-your-part.md), item 3).

## Tests

```powershell
./gradlew :shared-contracts:jvmTest :backend:test
./gradlew :backend:updateOpenApi   # after an API change: rewrites backend/openapi.json, then commit it
```

The S3 storage tests need an S3-compatible server and are skipped without one. To run them, start the `docker compose` stack above and first set `$env:FITPLATFORM_TEST_S3_ENDPOINT = "http://localhost:8333"`.

```powershell
./gradlew :mobile:domain:testAndroidHostTest :mobile:data:testAndroidHostTest :mobile:designsystem:testAndroidHostTest :mobile:shared:testAndroidHostTest
```

On macOS, the same common tests also run on the iOS simulator: `./gradlew :shared-contracts:iosSimulatorArm64Test :mobile:domain:iosSimulatorArm64Test :mobile:designsystem:iosSimulatorArm64Test :mobile:shared:iosSimulatorArm64Test`.

UI smoke tests drive the real app against a real backend. First start the test server: it keeps running, with a throwaway database holding one test account and one activity (stop it with Ctrl+C).

```powershell
./gradlew :backend:uiTestServer
```

Then, in a second terminal, with an Android emulator running:

```powershell
./gradlew :mobile:androidApp:connectedDebugAndroidTest
```

On a Mac, with the Xcode project generated: `xcodebuild -project mobile/iosApp/iosApp.xcodeproj -scheme iosApp -destination "platform=iOS Simulator,name=iPhone 17" test` (any iPhone simulator name works).

On Windows, if Gradle says the test passed but no test ran (the log shows `adb: failed to stat`), the folder path is too long for adb. Run from a shorter path, for example a drive letter made with `subst`.

## Notes

- Secrets (`JWT_SECRET`, database password, and later Garmin and OpenAI keys) live only in the backend's environment, never in the apps or the repository. `infra/.env` is git-ignored.
- `infra/.env.example` lists a throwaway test account for manual checks against a local database.
- API errors are RFC 9457 `problem+json` with stable codes; see [API contracts](docs/03-api-contracts.md). The machine-readable description is [`backend/openapi.json`](backend/openapi.json) (OpenAPI 3.1, generated from the code).
