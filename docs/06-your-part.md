# 6. What only you can provide

The app runs on your phone and those of friends you invite, and talks to a server you run. Only your own Garmin account is linked. It isn't in an app store yet; for one, Garmin takes its Connect Developer Program ([04-garmin-integration.md](04-garmin-integration.md)). Your three goals, and what each needs from you:

| Goal | What it needs from you | Item |
|---|---|---|
| The app on your iPhone | This Windows PC with Sideloadly, or a friend's Mac (both free, both again every 7 days), or the Apple Developer Program (USD 99 a year, no Mac, no renewing every week) | 3 |
| Activities from your watch show up in the app | A Garmin Personal API key, and your server | 1, 4 |
| Workouts and plans on the watch | A free intervals.icu account and its API key, pasted once in the app; or a USB cable. Garmin's own calendar is for businesses only | 2 |

Each item says why it's needed, how to get it, where it goes, and what's ready on our side.

**Secrets never go in the repository, the apps or a chat.** Keys and passwords go in the server's settings file (`/etc/fitplatform/server.env`), or in GitHub Actions secrets for CI.

## 1. Garmin Personal API key

- **Why:** activities from your watch come through it. Garmin made this tier for people building tools for their own data. It's free, self-serve, with no application. It covers activities (summaries and FIT files) and health data, but not the Training API (item 2). The server asks Garmin for new activities when you open the app, and every 10 minutes.
- **How:** sign in at [connect.garmin.com](https://connect.garmin.com), then Settings → Personal API token (`connect.garmin.com/app/settings/personalApiToken`). Create the key, with the longest validity offered (365 days).
- **Where it goes:** in the app, under Me → Settings → Garmin Connect. The server checks it with Garmin and keeps it encrypted; it isn't saved on the phone. The server needs `TOKEN_ENCRYPTION_KEY`. It must be the only email in `ALLOWED_EMAILS`. Or, without the app: on your computer, in `.fitplatform\garmin.env` in your user folder, as `GARMIN_PERSONAL_API_KEY=<the key>`. Then one command puts it on the server without showing it ([infra/server/README.md](../infra/server/README.md), "The Garmin key").
- **Ready on our side:**
  - the sync: new activities, and your older ones a few at a time ([04-garmin-integration.md](04-garmin-integration.md) §4.2);
  - FIT parsing, which turns a file into an activity with its laps, splits and best efforts;
  - matching an activity to the planned workout;
  - Garmin attribution ([04-garmin-integration.md](04-garmin-integration.md) §4.7).
- **When it ends:** the key expires after the time you chose, a year at most, and Garmin emails you a week before. Create a new one and paste it in the same place. Until then the app says the key no longer works.

## 2. Workouts in the Garmin calendar: your choice

Putting a workout in Garmin Connect's calendar takes Garmin's Training API. Garmin offers it only in its business tiers. Your ways to a workout on the watch:

- **a. A workout file on the watch by USB.** Works without any approval.
  - In the app, open a workout in Calendar and choose **Save for Garmin watch**. Get the file to a computer, connect the watch by USB, and copy the file into its `GARMIN/NewFiles` folder, as Garmin's developer documentation describes.
  - On the watch it's in the running activity's menu, under Training → My Workouts (names vary by model), not in Garmin Connect's calendar.
  - **Checked so far:** the file follows Garmin's documentation and reads back with Garmin's own decoder. Not tried on a watch yet: that needs yours.
- **b. A small app on the watch that fetches the workouts itself.** Not built yet.
  - Garmin documents this for its watch apps (Connect IQ, "Downloading Content"): the app downloads a workout file over the phone's connection, and the watch can then start that workout. No cable after the first install, and no approval.
  - It needs from you: the watch's model, and signing in to Garmin's free SDK tool on this computer.
- **c. Apply for Starter access.** The only way into Garmin Connect's calendar, but unlikely for a personal app.
  - [Garmin's form](https://www.garmin.com/en-US/forms/StarterGarminConnectDeveloperAccess/) says it's for "businesses, organizations and other commercial entities", and points people who want their own data to the Personal API (item 1).
  - It asks for a legal company name, a website, a privacy policy and a business model. It's only worth filling in if you have a company behind it.
- **d. Through [intervals.icu](https://intervals.icu), without a cable.** Built: Settings → intervals.icu.
  - intervals.icu is a training site with Garmin's approval, [free to use](https://www.intervals.icu/pricing/). It [puts the next 7 days' workouts into your Garmin Connect calendar](https://forum.intervals.icu/t/upload-planned-workouts-to-garmin-connect/1521), from where the watch takes them. The server [sends it your planned workouts](https://forum.intervals.icu/t/uploading-planned-workouts-to-intervals-icu/63624) as the FIT files this app already makes, and keeps them up to date when you move, change, skip or delete one.
  - **Your steps, once:**
    1. Make a free account at [intervals.icu](https://intervals.icu).
    2. In its Settings, connect Garmin Connect and tick **Upload planned workouts**.
    3. In its Settings, near the bottom under **Developer Settings**, copy the API key. In the app, open Settings → intervals.icu, paste it, and press Connect.
  - **Where the key goes:** from the app straight to your server, which keeps it encrypted with `TOKEN_ENCRYPTION_KEY`. It is not saved on the phone. Disconnect takes the coming workouts off intervals.icu and forgets the key.
  - Your workouts pass through intervals.icu's servers.
  - **For friends,** each of them would need a "Connect" button that signs in at intervals.icu instead of a pasted key. That [needs an app registered with intervals.icu](https://forum.intervals.icu/t/intervals-icu-oauth-support/2759), which they approve first, and a server that lets your friends sign up.
  - **Checked so far:** against a stand-in that answers as intervals.icu's API documentation describes. Not yet with intervals.icu itself: that needs your key.
  - Activities of other people's watches could come the same way today, but intervals.icu [expects to have to block Garmin's data for other apps](https://forum.intervals.icu/t/api-access-to-intervals-icu/609/752).
- **e. By hand.** The app shows the plan, and you create the workouts in Garmin Connect yourself.

Not an option: tools that sign in to Garmin Connect with your password. Garmin's terms forbid them, and so do this project's own rules.

## 3. The app on your iPhone

Apple itself offers two ways to install your own app: from a Mac with Xcode, or through the Apple Developer Program. Tools by others do from Windows what Xcode does (c). The third is tried: the app runs on an iPhone that way.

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
- **If you also want it on an Android phone:** that's free, as a signed APK installed directly. No Google account needed.

**c. This Windows PC with [Sideloadly](https://sideloadly.io/), free, again every 7 days.** The quickest way to see the app on your iPhone:

- **How it works:** GitHub's Mac builds the app (the workflow "iPhone with a free Apple ID"), `iphone-from-windows.ps1` puts your server's address in, and Sideloadly signs it with an Apple ID and installs it over the cable.
- **The catch:** Sideloadly isn't made by Apple, and you give it an Apple ID and its password. Use a second, free Apple ID for this, not the one with your photos and payments. Apple's limits for free accounts hold here too: 7 days, and at most 3 such apps on the phone. Sideloadly can renew the app by itself while it runs on this PC.
- **How:**
  1. In PowerShell, in the project's folder: `mobile\iosApp\iphone-from-windows.ps1 https://<your server>/`. It writes `build\FitPlatform.ipa`.
  2. Install Apple's [iTunes](https://www.apple.com/itunes/download/win64) and [iCloud](https://updates.cdn-apple.com/2020/windows/001-39935-20200911-1A70AA56-F448-11EA-8CC0-99D41950005E/iCloudSetup.exe) (these, not the Microsoft Store's: Sideloadly needs them), then [Sideloadly](https://sideloadly.io/). Restart the PC only if Sideloadly doesn't show the iPhone later.
  3. Connect the iPhone with a cable, open iTunes once, and tap Trust on the iPhone. In Sideloadly choose the iPhone, drop `FitPlatform.ipa` in, enter the Apple ID, leave automatic refreshing on and press Start. "Apple's login server refused the request (HTTP 503)" is Apple's sign-in, not the app: wait 10 minutes and press Start once more.
  4. On the iPhone: Settings → General → VPN & Device Management → the Apple ID → Trust. Then Settings → Privacy & Security → Developer Mode → on, and let it restart.
- **Every 7 days** Sideloadly renews the app by itself when this PC is on and sees the iPhone, over the cable, or over Wi-Fi once that is set up. Otherwise do step 3 again; the app keeps its data as long as it is the same Apple ID.
- **Checked so far:** the script, on Windows in CI, with the app GitHub's Mac built; and on 20 December 2026 Sideloadly 0.80 signed it and installed it on an iPhone with iOS 26.6.1, where the app signs in and shows today's run.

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
  - a backup every night, which you can lock and bring home ([infra/server/README.md](../infra/server/README.md), Backups).

  CI starts the same stack on every change and checks HTTPS, the sign-up rule and that a locked backup can be restored.

## 9. An email account for the server

- **Why:** the server emails a code to confirm a new account and to reset a password. Until then both are off, and new people need an invite from a friend.
- **How, free, for a small group:** a Gmail account with [2-Step Verification](https://myaccount.google.com/security) on, then an [app password](https://myaccount.google.com/apppasswords) for it. Better a new account than your own: people see its address. For a store, a mail service and your own domain, so the codes don't land in spam.
- **Where it goes:** a file `mail.env` in `.fitplatform`, in your user folder, then the command at the top of [mail.sh](../infra/server/mail.sh):

  ```
  MAIL_HOST=smtp.gmail.com
  MAIL_USER=<the address>
  MAIL_PASSWORD=<the app password>
  OPEN_SIGN_UP=true
  ```
  Leave the last line out to keep it to invited people.
- **Ready on our side:** the codes, the pages in the app, and limits on how many go out.

## 10. Before the app goes into a store

Nothing here is needed for you and your friends.

- **Who you are, for the terms:** `LEGAL_NAME`, `LEGAL_CONTACT` (an email address people can write to) and `LEGAL_COUNTRY` in the server's settings. A lawyer should read the pages in [legal/](legal/README.md) once.
- **Store accounts:** Google Play Console (USD 25, once) and the Apple Developer Program (USD 99 a year).
- **Streethold Plus:** it can't take money until two subscriptions exist in both stores, `plus_monthly` (USD 1.99) and `plus_yearly` (USD 14.99), and the server can check a purchase (the `PLUS_` settings in [application.yml](../backend/src/main/resources/application.yml)). The two free weeks are set there too: in Google Play an offer on each with a free phase of two weeks, for people who never had a subscription in this app; in the App Store both in one subscription group, each with an introductory offer of two free weeks. The app shows whatever prices and trial the stores have. Then switch on "Plus costs money" in the admin panel. Until then everyone has every feature; from then on territory, town runs and ranks close for whoever has no Plus.
- **Before Plus costs money:** The public server for a town's streets (Overpass) isn't meant for a paid app: your own, set with `STREETS_BASE_URL`. [VersaTiles](https://versatiles.org/terms/), which has the map outside your own region, is free for commercial apps too, but asks those with a lot of traffic to donate or run their own.
- **The name:** look for "Streethold" in both stores and in the trademark registers of the countries you start in.
- **Garmin's notes:** the device names and "Garmin" beside its data must come back before anyone else connects a Garmin ([04-garmin-integration.md](04-garmin-integration.md) §4.7).
- **Languages:** someone who grew up with German and someone with Albanian should read the app once.
- **The stores' questions:** the answers are in [store/listing.md](store/listing.md). Both also ask whether you are a trader in the EU, which you are once you sell Plus there; they then show your address, email and phone number.
- **Admins:** `ADMIN_EMAILS` in the server's settings; without it, the emails in `ALLOWED_EMAILS`. The panel is at `/admin` on your server's address.

## Optional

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
- a cloud storage bucket.

The drafts in [store/](store/listing.md) stay, in case you change your mind. The privacy policy is still needed if you apply for Starter (item 2c).

## Checks on your devices

- **A real watch, end to end:** run, then the activity appears in the app with no action from you.
- **Workouts:** with item 2a or 2b, the workout is on the watch. Run it, and the app matches it step by step.
- **Startup speed on an Android phone, if you have one and are curious:**
  1. Connect the phone over USB, with developer options on.
  2. Start `./gradlew :backend:uiTestServer`.
  3. Run `adb reverse tcp:8080 tcp:8080`, then `./gradlew :mobile:baselineprofile:connectedBenchmarkReleaseAndroidTest -Pfitplatform.apiBaseUrl=http://localhost:8080/`.

  It compares cold starts with and without the baseline profile ([05-roadmap.md](05-roadmap.md), Phase 7, performance).
