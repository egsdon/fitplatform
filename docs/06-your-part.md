# 6. What only you can provide

The app is for you alone. It runs on your phone, talks to a server you run, and reads your own Garmin account. Nothing goes to an app store. Your three goals, and what each needs from you:

| Goal | What it needs from you | Item |
|---|---|---|
| The app on your iPhone | A friend's Mac (free, but again every 7 days) or the Apple Developer Program (USD 99 a year, no Mac) | 3 |
| Activities from your watch show up in the app | A Garmin Personal API key, and your server | 1, 4 |
| Workouts and plans in the Garmin calendar | Garmin's approval of a business tier, or one of two workarounds | 2 |

Each item says why it's needed, how to get it, where it goes, and what's ready on our side.

**Secrets never go in the repository, the apps or a chat.** Keys and passwords go in the server's settings file (`/etc/fitplatform/server.env`), or in GitHub Actions secrets for CI.

## 1. Garmin Personal API key

- **Why:** activities from your watch come through it. Garmin made this tier for people building tools for their own data. It's free, self-serve, with no application. It covers activities (summaries and FIT files) and health data, but not the Training API (item 2). The server asks Garmin for new activities when you open the app, and every 10 minutes.
- **How:** sign in at [connect.garmin.com](https://connect.garmin.com), then Settings → Personal API token (`connect.garmin.com/app/settings/personalApiToken`). Create the key, with the longest validity offered (365 days).
- **Where it goes:** on your computer, in `.fitplatform\garmin.env` in your user folder, as `GARMIN_PERSONAL_API_KEY=<the key>`. Then one command puts it on the server without showing it ([infra/server/README.md](../infra/server/README.md), "The Garmin key").
- **Ready on our side:**
  - the sync: new activities, and your older ones a few at a time ([04-garmin-integration.md](04-garmin-integration.md) §4.2);
  - FIT parsing, which turns a file into an activity with its laps, splits and best efforts;
  - matching an activity to the planned workout;
  - Garmin attribution ([04-garmin-integration.md](04-garmin-integration.md) §4.7).
- **When it ends:** the key expires after the time you chose, a year at most, and Garmin emails you a week before. Create a new one and run the same command again. Until then the app says the key no longer works.

## 2. Workouts in the Garmin calendar: your choice

Putting a workout in Garmin Connect's calendar, and from there on the watch, takes Garmin's Training API. Garmin offers it only in its business tiers. Three ways:

- **a. Apply for Starter access.**
  - It's free. Apply with [Garmin's form](https://www.garmin.com/en-US/forms/StarterGarminConnectDeveloperAccess/).
  - Garmin's overview says the program supports "individual developers", but describes Starter as for organizations, so Garmin may say no.
  - The form asks for an organization name, a privacy policy URL, a business model and expected users. Answer honestly: a personal app, one user.
  - For the privacy policy, the draft in [legal/](legal/README.md) can be published for free, for example with GitHub Pages. I can prepare that.
  - If approved, activities also arrive the moment Garmin has them, by push, to your server's address (item 4).
  - The app already credits Garmin the way its API brand guidelines ask ([04-garmin-integration.md](04-garmin-integration.md) §4.7). You can ask Garmin to confirm that when you apply, or write to connect-support@developer.garmin.com.
- **b. Workout files on the watch by USB, no approval needed.**
  - The app would save a workout as a FIT workout file, and you copy it into the watch's `GARMIN/NewFiles` folder with a cable.
  - It appears in the watch's list of workouts, not in Garmin Connect's calendar.
  - Garmin doesn't document this for watches. Forum reports say it works on many models and is unreliable on some.
  - Not built yet: say if you want it.
- **c. By hand.** The app shows the plan, and you create the workouts in Garmin Connect yourself.

Not an option: tools that sign in to Garmin Connect with your password. Garmin's terms forbid them, and so do this project's own rules.

## 3. The app on your iPhone

Apple lets you install your own app in only two ways: from a Mac with Xcode, or through the Apple Developer Program.

**a. A friend's Mac, free, but again every 7 days.**
- Xcode, signed in with your own Apple ID, builds the app and installs it on your iPhone over the cable.
- With a free Apple ID, Apple makes the app stop opening after 7 days, until you install it again from the Mac. Your data is on the server, so nothing is lost, but you'd need the Mac every week.
- Free accounts can't use push notifications. This build leaves them out, and the app refreshes when you open it instead.
- **What the Mac needs:** Xcode, free from the App Store (a large download), opened once so it adds its iOS part. It has to be new enough for your iPhone's iOS version. A script downloads the rest into the project's folder, so deleting that folder takes it off the Mac again.
- **How**, in the Mac's Terminal, with your server's address:
  ```bash
  git clone https://github.com/egsdon/fitplatform
  fitplatform/mobile/iosApp/install-on-iphone.sh https://<your server>/
  ```
  The first run takes about half an hour. It then opens Xcode and lists what to click: add your Apple ID, choose your name as the team, choose your iPhone, press play.
- **Every 7 days:** connect the iPhone to that Mac, open the same project in Xcode and press play.
- **When you're done with the Mac:** remove your Apple ID in Xcode's settings, under Accounts.
- **Checked so far:** CI runs the script on one of GitHub's Macs and builds the app for a real iPhone, unsigned. Signing it and installing it on an iPhone is not tried yet: that takes an Apple ID and a phone.

**b. The Apple Developer Program, USD 99 a year, no Mac at all.** The recommended way if you use the app for long:

- **Why:** with the program, CI builds the app on GitHub's Macs and uploads it, and Apple's TestFlight app installs it on your iPhone. Testing within your own developer team needs no App Store review. Each build works for 90 days, and CI can make a new one whenever needed.
- **How:**
  1. Enroll at [developer.apple.com/programs](https://developer.apple.com/programs/) as an individual (USD 99 a year). It needs an Apple ID with two-factor authentication, and Apple can take a day or two to approve.
  2. Once approved, in [Certificates, Identifiers & Profiles](https://developer.apple.com/account/resources/identifiers/list), register the App ID `io.fitplatform.app`. Then in [App Store Connect](https://appstoreconnect.apple.com), add the app: Apps → + → New App, choosing that App ID. Any name works; nobody else sees it.
  3. In App Store Connect, Users and Access → Integrations → App Store Connect API, create a team key with the App Manager role. Download its `.p8` file (Apple offers it once), and note its Key ID and the Issuer ID.
  4. Install TestFlight from the App Store on your iPhone.
- **Where it goes:** the key file's contents, its Key ID and the Issuer ID go in the repository's GitHub Actions secrets (repository Settings → Secrets and variables → Actions), never in a chat. Tell me when they're there, and your Team ID (Membership details), which isn't secret.
- **Ready on our side:** the iOS app builds and is tested in CI on an iPhone simulator. Still to do: the CI job that signs the app and uploads it to TestFlight. It gets written and tested once the account exists.
- **Not recommended:** Windows tools that install apps with a free Apple ID (such as Sideloadly). The app stops opening every 7 days until you install it again from this computer, and the tool needs your Apple ID password.
- **If you also want it on an Android phone:** that's free, as a signed APK installed directly. No Google account needed.

## 4. Your server

The app talks to your own server: the backend and its database. The server also asks Garmin for new activities, so it has to be always on. You chose a small cloud server, about USD 5–7 a month: the smallest size, with 1 GB of memory, is enough.

- **How:** the steps are in [infra/server/README.md](../infra/server/README.md):
  1. Create an Ubuntu server with the SSH key `fitplatform_server.pub` from your `.ssh` folder.
  2. Send me the server's IP address. It isn't secret.

  You don't need a domain: the server can use a free address made from its IP.
- **Where it goes:** nothing from you except the Garmin key later. The server's own secrets (database password, sign-in secret, encryption key) are made on the server when it's set up, and stay there in `/etc/fitplatform/server.env`.
- **Ready on our side:** one command sets up a fresh server:
  - Docker, a firewall that opens only SSH, HTTP and HTTPS, and swap;
  - PostgreSQL, the backend, and HTTPS through Caddy, which renews the certificate itself;
  - only your email can create an account;
  - a backup every night.

  CI starts the same stack on every change and checks HTTPS, the sign-up rule and a backup.

## Optional

- **The AI coach:** a weekly review of your training. Choose Claude (Anthropic) or OpenAI, and create an API key with a spending limit. A review is one or two model calls. Without a key, everything else works and the coach says it isn't connected.
- **Pushes:** these make the app refresh the moment an activity arrives, instead of when you open it.
  - Android: a free [Firebase](https://console.firebase.google.com) project with an Android app `io.fitplatform.app`. Its service-account key (JSON) goes on the server (`FCM_CREDENTIALS_FILE`), and its `google-services.json` goes at `mobile/androidApp/google-services.json` when building (git ignores it).
  - iPhone: an APNs key (`.p8`) from the Apple Developer account (item 3), with its Key ID and your Team ID (`APNS_KEY_FILE`, `APNS_KEY_ID`, `APNS_TEAM_ID`), and Push Notifications turned on for the App ID.
- **FIT files from your watch:** real files make good test fixtures. Garmin Connect: an activity's ⚙ menu → Export Original. They hold your GPS tracks and this repository is public, so I'd cut the start and end before committing any, and show you first.
- **Another language:** a translator. The app's text and formats are in `values/` (`strings.xml`, `formats.xml`), ready for a `values-<language>` folder ([01-architecture.md](01-architecture.md) §1.6).

## No longer needed

The following are not needed for an app only you use:
- a Google Play account;
- store listings and screenshots;
- testers;
- terms of use;
- a cloud storage bucket.

The drafts in [legal/](legal/README.md) and [store/](store/listing.md) stay, in case you change your mind. The privacy policy is still needed if you apply for Starter (item 2a).

## Checks on your devices

- **A real watch, end to end:** run, then the activity appears in the app with no action from you.
- **Workouts:** with item 2a or 2b, the workout is on the watch. Run it, and the app matches it step by step.
- **Startup speed on an Android phone, if you have one and are curious:**
  1. Connect the phone over USB, with developer options on.
  2. Start `./gradlew :backend:uiTestServer`.
  3. Run `adb reverse tcp:8080 tcp:8080`, then `./gradlew :mobile:baselineprofile:connectedBenchmarkReleaseAndroidTest -Pfitplatform.apiBaseUrl=http://localhost:8080/`.

  It compares cold starts with and without the baseline profile ([05-roadmap.md](05-roadmap.md), Phase 7, performance).
