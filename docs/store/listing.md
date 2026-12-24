# Store listings (draft)

Text for Google Play and the App Store, and the answers to their privacy questions. Like the [privacy policy](../legal/privacy-policy.md), the answers describe what the code does as of 15 Dec 2026. They change when it does, for example once Garmin sync arrives.

The text names only features that work today. Automatic Garmin sync and the AI coach are described as coming until they are switched on.

## Names and short texts

| Field | Limit | Text |
|---|---|---|
| App name | Play 30, App Store 30 | Streethold |
| App Store subtitle | 30 | Plans built from your runs |
| Play short description | 80 | Training plans and progress from your watch's runs, with a calendar that adapts. |
| Category | | Health & Fitness (both stores) |
| App Store keywords | 100, comma-separated | running,training plan,fit file,marathon,half marathon,5k,10k,pace,heart rate,vo2max,calendar |

## Full description (Play: 4000 characters; App Store: 4000)

> Streethold turns the runs your watch records into a training plan that fits your life, and shows how you're progressing.
>
> **Your activities**
> - Import .FIT files from your watch, one at a time or as a ZIP.
> - See each run in detail: a map of your route; pace, heart rate, elevation and cadence charts; splits, laps and best efforts.
> - Your records: fastest 1 km, 5 km, 10 km, half marathon and more, and your longest run.
> - Opened activities stay readable offline.
>
> **Training plans**
> - Plans for your first 5K, or a 5K, 10K, half marathon or marathon on your race date.
> - No race? Raise your VO2max, get faster, run longer, get fitter, stay fit, or come back after a break.
> - Built from your recent running, the days you can train and how hard you want it, and changed with you as you go.
> - Base, build and peak phases, recovery weeks and a taper.
> - Weekly volume and long runs grow within safe limits.
> - Paces come from a recent race or best effort, or heart-rate zones when there's none.
> - Move, skip or change any workout. Your runs are matched to planned workouts, with a step-by-step comparison.
>
> **Progress**
> - Weekly volume, consistency and training load over the last weeks.
> - A VO2max estimate and race predictions.
> - Every number says whether it was measured by your device, calculated by the app, or entered by you. Nothing is made up.
>
> **Yours to keep**
> - Export everything stored about you as one ZIP, including your original files.
> - Delete your account and all its data from the app at any time.
> - No ads, no tracking, no analytics.
>
> **Coming next**
> - Automatic import from Garmin Connect.
> - An AI coach that reviews your week and proposes changes you can apply or dismiss.
>
> Streethold gives general training guidance, not medical advice. Check with a doctor before starting a new training programme.

Before publishing, check Garmin's brand guidelines if the text names Garmin. "Garmin" and "Garmin Connect" are their trademarks.

## Google Play: Data safety form

**Overview questions**

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | Yes |
| Is all of the user data collected by your app encrypted in transit? | Yes, once the backend is served over HTTPS (item 5) |
| Do you provide a way for users to request that their data is deleted? | Yes: in the app (Profile → Delete account) |

**Data types**

| Data type | Collected | Shared | Optional? | Purposes |
|---|---|---|---|---|
| Personal info → Name | Yes (display name) | No | Required | App functionality, Account management |
| Personal info → Email address | Yes | No | Required | App functionality, Account management |
| Health and fitness → Health info | Yes (heart rate, max/resting HR, height, weight) | No | Optional | App functionality |
| Health and fitness → Fitness info | Yes (activities, plans) | No | Optional | App functionality |
| Location → Precise location | Yes: GPS routes inside the files you import, not the phone's location | No | Optional | App functionality |
| Files and docs | Yes (the imported .FIT files) | No | Optional | App functionality |
| Device or other IDs | Yes: the push address Firebase gives the app, and the Firebase installation ID it is made from | No | Required | App functionality |
| App info and performance → Crash logs, Diagnostics | Yes: where the app stopped, its version, the phone's model and system | No | Required | Analytics |

Everything else is "not collected": app activity, contacts, photos, messages, audio, financial info.

**Sharing.** "Shared" means given to a third party. None of these counts:
- the AI provider, which processes data on our behalf as a service provider;
- Google's and Apple's push services, which deliver the app's pushes for us;
- Garmin, a connection the user starts themselves.

Re-check this when the coach's provider is chosen, against Google's current definitions.

**App content**
- Ads: none.
- Target audience: 16 and over, or what you choose in the terms.
- Health app declaration: fitness, not medical.

## App Store: App Privacy ("nutrition labels")

**Data linked to you.** None of it is used for tracking.

| Category | Type | Use |
|---|---|---|
| Contact Info | Name, Email Address | App Functionality |
| Health & Fitness | Health, Fitness | App Functionality |
| Location | Precise Location (from imported files) | App Functionality |
| User Content | Other User Content (imported files, plans) | App Functionality |
| Identifiers | User ID | App Functionality |

[Decide whether the push address counts as a Device ID under Apple's current definitions: it is a token Apple issues to deliver the app's pushes, used for nothing else.]

**Data not collected:**
- Usage Data;
- Diagnostics;
- Purchases;
- Financial Info;
- Contacts;
- Browsing or Search History;
- Sensitive Info.

**Tracking:** No.

**Age rating:** no objectionable content. Expected 4+; answer the questionnaire as it stands when you submit.

## Still needed from you

- The privacy policy's URL ([../legal/README.md](../legal/README.md)), required by both stores.
- A support URL or email.
- Screenshots. I can capture them from the Android emulator and, through CI, the iOS simulator, with demo data, once the text is final.
- Testers' emails for Play's internal testing track and TestFlight.
