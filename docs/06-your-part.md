# 6. What only you can provide

Everything else is built, or being built, so that these are the last steps. Each item says:
- why it's needed;
- how to get it;
- where it goes;
- what's ready on our side.

**Secrets never go in the repository, the apps or a chat.** Keys and passwords go in the backend's environment (`infra/.env` locally, which git ignores; the host's secret settings in production), or in GitHub Actions secrets for CI.

## Start these now: they take days or weeks

### 1. Garmin Starter application

- **Why:** publishing workouts to the Garmin calendar needs the Training API. Only the approved Starter tier has it ([04-garmin-integration.md](04-garmin-integration.md) §4.1). It is also the production path for activity sync, by push.
- **How:** apply through the Garmin Connect Developer Program. The form asks for:
  - an organization name;
  - a privacy policy URL (item 7 gives you a draft to publish);
  - your business model and expected user numbers.

  Garmin quotes 1–4 weeks of integration work after approval.
- **Where it goes:** like the Personal key (item 2), and the backend needs a public address for Garmin's webhooks (item 5).
- **Ready on our side:** Phase 5 waits on this approval, and nothing of it is built yet. Its API is only documented to approved developers. The app already credits Garmin the way Garmin's API brand guidelines ask ([04-garmin-integration.md](04-garmin-integration.md) §4.7). If you want Garmin to confirm it, ask when you apply, or write to connect-support@developer.garmin.com.

### 2. Garmin Personal key (development)

- **Why:** to develop and test activity sync (Phase 3) on your own account. It's self-serve, free, for your own data only, and pull-only.
- **How:** create it in the Garmin Connect developer portal. Save the program's API documentation where you can open it, **outside this public repository**: it describes the endpoints, and Garmin's terms may not allow publishing it. Point me to it when you hand over the key.
- **Where it goes:** the backend's environment (names and notes in [infra/.env.example](../infra/.env.example)):
  - `GARMIN_CLIENT_ID` and `GARMIN_CLIENT_SECRET`;
  - `GARMIN_AUTHORIZE_URL` and `GARMIN_TOKEN_URL`, from Garmin's OAuth 2.0 PKCE spec;
  - `GARMIN_REDIRECT_URI`: the server's public address of `/api/v1/integrations/garmin/callback`, registered in the portal exactly as written;
  - `TOKEN_ENCRYPTION_KEY`, which you make yourself: `openssl rand -base64 32`. Keep it: changing it means connecting Garmin again.
- **Ready on our side:** connecting is built on the backend (sign-in with PKCE, encrypted tokens, refresh, disconnect, status), and tested against a standard OAuth stand-in, not yet against Garmin. The app's Garmin card (Profile) connects and disconnects. Still to come, from Garmin's docs once you have the key, what talks to Garmin's endpoints (activities, the user id, deregistration) and the sync queue. Writing those from guesses would mean inventing their API, which the brief rules out.

### 3. Apple Developer Program and Google Play Console accounts

- **Why:** TestFlight, the App Store and Google Play, and Apple push notifications. Apple's enrollment can take a few days to verify.
- **How:** Apple Developer Program (USD 99 a year) and Google Play Console (USD 25 once), as an individual or an organization. Use the same organization as the Garmin application if you have one.
- **Where it goes:**
  - App ids, already set: `io.fitplatform.app` on both platforms. Tell me if you want a different one before the first upload, since it can't change afterwards.
  - Apple: a signing certificate and an App Store Connect API key, as GitHub Actions secrets, so CI can upload builds to TestFlight.
  - Google: an upload key and a service account for Play, the same way.
- **Ready on our side:** the release build exists and CI builds it. The upload steps get written once the accounts exist.

## Decide

### 4. The AI coach's provider and key

- **Why:** the coach's weekly review needs a language model. Everything around the model is built: the athlete snapshot, the rules every proposal must pass, schema checks, the call log, limits. Until a model is set up, the app says the coach isn't connected.
- **How:** choose Claude (Anthropic) or OpenAI. Create an API key in that provider's console, with a spending limit. A review is one or two model calls, at most 5 a day per person (configurable).
- **Where it goes:** the backend's environment. The variable names will be in `infra/.env.example` once the adapter is built.
- **Ready on our side:** the adapter for your choice gets built as soon as you say which.

### 5. Hosting

- **Why:** for the app to work away from your computer, and for Garmin's webhooks, which need a public HTTPS address.
- **What it needs:**
  - a server or container host for the backend (Java 21);
  - PostgreSQL;
  - an S3-compatible bucket for the original FIT files;
  - a domain with HTTPS.
- **Where it goes:** the variables in [infra/.env.example](../infra/.env.example), and the apps' server address.
- **Ready on our side:** the backend builds as one runnable jar, or as a container image from `backend/Dockerfile` that most hosts can build and run as is ([README](../README.md#as-a-container)). Both are configured by those variables. CI builds the image on every change and checks that it starts and creates an account. Choosing and paying for a host is yours.

## Give me

### 6. FIT files from your watch

- **Why:** real files are the test fixtures for parsing and for planned-versus-done matching. A file from your own watch catches what generated ones don't.
- **What:**
  - an easy run;
  - an interval session done from a planned workout;
  - a trail run;
  - a swim, ride or strength session if you do them.

  Garmin Connect: an activity's ⚙ menu → Export Original.
- **Where it goes:** a folder on your computer; tell me where. **They hold your GPS tracks, often starting at home, and this repository is public.** Before any goes in, I'll move the track elsewhere or cut its start and end, and show you what's committed.

### 7. Privacy policy and terms

- **Why:** both app stores and the Garmin application require a privacy policy at a public URL.
- **How:** I'll draft both from what the app actually collects and does (accounts, training data, the coach's model calls, Garmin data and its attribution, export and deletion). You review them, change what's yours to decide (who you are, your contact, your jurisdiction) and publish them.
- **Ready on our side:** drafts of both, in [legal/](legal/README.md). Fill in the bracketed parts (who you are, contact, country, minimum age, providers, backup period), have them reviewed, and publish them at a public URL. Send me the URL for the apps' sign-up and Profile screens.

### 8. Push notifications

- **Why:** a silent push when an activity arrives or is deleted, so the app refreshes without being opened. Nothing shows on the phone, and the app never asks for permission to notify.
- **How:**
  - Android: in the [Firebase console](https://console.firebase.google.com), create a project and add an Android app with the package `io.fitplatform.app`. Then Project settings → Service accounts → Generate new private key: a JSON file.
  - iOS: in your Apple Developer account (item 3), Certificates, Identifiers & Profiles → Keys → add a key with "Apple Push Notifications service (APNs)". Download its `.p8` file (Apple offers it once) and note its Key ID and your Team ID (Membership details). Turn on Push Notifications for the App ID `io.fitplatform.app`.
- **Where it goes:** never the repository or a chat.
  - The backend's environment (names in `infra/.env.example`): `FCM_CREDENTIALS_FILE`, the path to the Firebase JSON key on the server; `APNS_KEY_ID`, `APNS_TEAM_ID`, and `APNS_KEY_FILE`, the path to the `.p8` file. `APNS_ENVIRONMENT=SANDBOX` only for builds run from Xcode.
  - The Android build: the Firebase app's `google-services.json` (Project settings → Your apps), at `mobile/androidApp/google-services.json` on the machine that builds the release. Git ignores it there. A build without it works, with no pushes.
  - iOS needs nothing more: the app asks Apple for its address once it is signed with your team and the App ID has Push Notifications.

  Each platform works without the other. The server logs which are on when it starts.
- **Ready on our side:**
  - the backend keeps each phone's push address and sends through Firebase and Apple, checked against stand-ins for both;
  - the apps register their address while someone is signed in, refresh when a push comes, and stop pushes on signing out. Pushes are silent, so neither app asks for permission to notify.

### 9. Store listings and testers

- **Store listings:** drafted in [store/listing.md](store/listing.md):
  - name, subtitle, short and full descriptions, keywords and category;
  - the answers to Google Play's data-safety form and Apple's privacy labels.

  You approve or change them. Screenshots come once the text is final.
- **Testers:** email addresses for TestFlight and for Play internal testing.

## Checks that need you or your devices

- **A real watch, end to end:** run → the activity appears in the app with no action from you (Phase 3); a planned interval workout → on the watch → run it → matched step by step (Phase 5).
- **An iPad:** the tablet layout has been tested on Android only. iOS runs in CI on an iPhone simulator.
- **Screen readers:** a pass with TalkBack and VoiceOver. The automated checks find size, label and contrast problems. Only a person can tell if the order and wording make sense. The iOS audit also flags two elements it doesn't name; VoiceOver would find them.
- **Startup speed on a real Android phone:** connect the phone over USB with developer options on, start `./gradlew :backend:uiTestServer`, then run `adb reverse tcp:8080 tcp:8080` and `./gradlew :mobile:baselineprofile:connectedBenchmarkReleaseAndroidTest -Pfitplatform.apiBaseUrl=http://localhost:8080/`. It compares cold starts with and without the baseline profile; on the emulator the difference was within noise ([05-roadmap.md](05-roadmap.md), Phase 7, performance).
- **Pushes on real phones,** once item 8's keys are in place: sign in on the phone, then put the app in the background and import a `.FIT` file from another device. The phone's Activities list should have it on opening, without a pull to refresh, usually within a minute. Android delivers to the emulator too; iOS needs a real iPhone, or a Mac's simulator with the sandbox environment.
- **A second language, if you want one:** a translator. The app's text and its date and number formats are in `values/` (`strings.xml`, `formats.xml`), ready for a `values-<language>` folder. The server's text is still English ([01-architecture.md](01-architecture.md) §1.6).
