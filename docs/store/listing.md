# Store listings (draft)

Text for Google Play and the App Store, and the answers to their questions. Like the [privacy policy](../legal/privacy-policy.md), the answers describe what the code does as of 24 Dec 2026, and change when it does.

## Names and short texts

| Field | Limit | Text |
|---|---|---|
| App name | Play 30, App Store 30 | Streethold |
| App Store subtitle | 30 | Running plans that fit you |
| Play short description | 80 | Record your runs, train with a plan made for you, and hold your streets. |
| Category | | Health & Fitness (both stores) |
| App Store keywords | 100, comma-separated | run,tracker,training,5k,10k,half,marathon,vo2max,couch,pace,treadmill,gps,coach,workout,territory |

## Full description (Play: 4000 characters; App Store: 4000)

> Record your runs, follow a plan made for you, and make your town's streets your own.
>
> **Run**
> - Distance, time and pace on a road that moves as fast as you do, or on the map.
> - Workouts told step by step, and the way along a route.
> - On your lock screen while the phone stays in your pocket.
> - On a treadmill too, and with a Bluetooth heart rate strap.
> - No watch needed. Runs from Apple Health, Health Connect and FIT or GPX files come in too.
>
> **A plan that fits you**
> - For your first 5K, a 5K, 10K, half marathon or marathon. Or without a race: raise your VO2max, get faster, run longer, get fitter, stay fit, or come back after a break.
> - It asks what you want, which days you have and how hard it may be, and starts from what you run now.
> - Weeks and long runs grow step by step, with easier weeks between.
> - Move, skip or change any day. Say how a run felt, and the plan listens.
>
> **See how it goes**
> - Every run with its map, splits, pace, heart rate and climb.
> - Your records, your weeks, and your year as a sky full of runs.
> - Share a run as a picture or a video, with the start and end cut off.
>
> **With friends**
> - A feed with cheers and comments. Your friends see how far you ran, not where.
> - The week's points side by side, and a crew with one goal.
>
> **Streethold Plus**
> - Hold the streets you run most, and win them from others in your town.
> - Runs that save the streets you are about to lose.
> - Ranks, racing your own best run, and live runs with friends.
>
> **Yours**
> - No ads and no tracking.
> - Export everything, or delete your account, in the app.
>
> Streethold gives general training guidance, not medical advice. Ask a doctor before you start training if you are unsure.

For the App Store, Apple also wants the price, the length and the renewal of a subscription in the text, with links to the terms and the privacy policy. Add them once the prices are set there.

"Apple Health" and "Health Connect" are others' names: check their rules for using them before publishing. Garmin isn't named, because its key today is for one person ([04-garmin-integration.md](../04-garmin-integration.md)). Once everyone can connect it, name it here, and see §4.7 there for what Garmin asks for inside the app.

## Google Play: Data safety form

**Overview questions**

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | Yes |
| Is all of the user data collected by your app encrypted in transit? | Yes |
| Do you provide a way for users to request that their data is deleted? | Yes: in the app (Settings → My account → Delete account), and at `/legal/delete-account` on the server |

**Data types.** All of it is collected, none of it shared.

| Data type | What | Optional? | Purposes |
|---|---|---|---|
| Personal info → Name | Display name and username | Required | App functionality, Account management |
| Personal info → Email address | | Required | App functionality, Account management |
| Personal info → Phone number | On the profile | Optional | Account management |
| Personal info → User IDs | The account's number | Required | App functionality, Account management |
| Personal info → Other info | Birth date and sex, for the plan and zones | Optional | App functionality |
| Financial info → Purchase history | Which subscription, and until when | Optional | App functionality |
| Health and fitness → Health info | Heart rate, height, weight, pain; sleep, heart rate variability, steps from Health Connect | Optional | App functionality |
| Health and fitness → Fitness info | Runs, workouts, plans | Optional | App functionality |
| Location → Precise location | The route while recording, also with the screen off; a route near you | Optional | App functionality |
| Location → Approximate location | The weather, to about 10 km | Optional | App functionality |
| Photos and videos → Photos | On a run, and the profile picture | Optional | App functionality |
| Files and docs | FIT and GPX files you import | Optional | App functionality |
| App activity → Other user-generated content | Notes, comments, reports | Optional | App functionality |
| App activity → App interactions | Whether the app is open now, in the server's memory only | Required | App functionality |
| App info and performance → Crash logs, Diagnostics | Where the app stopped, its version, the phone's model and system | Required | Analytics |
| Device or other IDs | The push address Firebase gives the app | Required | App functionality |

**Sharing.** "Shared" means given to a third party. None of these counts: what other runners see because the person chose it; the hosting company, the email service and Google's and Apple's push services, which work for us; Garmin and intervals.icu, which the person connects. The maps' servers see the phone's internet address and the part of the map it asks for.

**Declarations**

| Where in the Play Console | Answer |
|---|---|
| Foreground service: location | Records a run the person started, with the screen off. A notification shows it all the while. |
| Foreground service: health | Keeps the time and heart rate of a treadmill run the person started, with the screen off. |
| Health apps | Activity and fitness. Not a medical app. |
| Health Connect, reading | Exercise, distance and heart rate: runs from other watches. Resting heart rate, heart rate variability, sleep, steps and weight: shown on Body. |
| Health Connect, writing | Exercise and distance: the runs recorded here. |
| Ads | None |
| Target audience | 16 and over |
| Content made by users | Yes: names, pictures, comments. They can be reported, people can be blocked, and there are [rules](../legal/community-rules.md). |
| Access for the reviewers | A test account with Plus, a few runs and a plan. |

Both foreground services need a short video each: start the recording, switch the screen off, show the notification.

A personal Play account made since November 2023 must run a closed test before it may publish. Look up how many testers and days it is now.

## App Store: App Privacy

**Data linked to you.** None of it is used for tracking.

| Category | Type | Use |
|---|---|---|
| Contact Info | Name, Email Address, Phone Number | App Functionality |
| Health & Fitness | Health, Fitness | App Functionality |
| Location | Precise Location, Coarse Location | App Functionality |
| User Content | Photos or Videos, Other User Content | App Functionality |
| Identifiers | User ID, Device ID (the push address) | App Functionality |
| Purchases | Purchase History | App Functionality |
| Usage Data | Product Interaction (whether the app is open now) | App Functionality |
| Diagnostics | Crash Data | App Functionality |
| Other Data | Birth date, sex | App Functionality |

**Tracking:** No.

**For the review:**
- A test account with Plus, a few runs and a plan.
- Background location: "Records a run the person started while the phone is locked." Background audio: "Says the next step of a workout and the next turn." Bluetooth: "Reads a heart rate strap during a run."
- Apple Health: read for sleep, heart, steps, weight and runs from a watch; written with the runs recorded here. Never used for advertising, never passed on.
- Content made by users: it can be reported, people can be blocked, and there are rules.

**Age rating:** answer the questionnaire as it stands when you submit. It asks about content made by users.

## Pictures

In [pictures/](pictures/), of made-up runners in Copenhagen: `android/` for Google Play (1080 × 1920, and `wide.jpg` for the top of the page) and `iphone/` for the App Store (6.9 inch, 1320 × 2868).

To make them again when the look changes:

1. **iPhone screens:** run the workflow "Store pictures" on GitHub and download what it kept.
2. **Android screens:** `STORE=1 ./gradlew :backend:uiTestServer`, then the app on an emulator, signed in as `robin@fitplatform.test`.
3. `python docs/store/make-pictures.py <folder of screens> android` (or `iphone`) puts the words and the sky around them.

## Still needed from you

The accounts, names and keys are in [06-your-part.md](../06-your-part.md), item 10. For the listing itself:

- A support address (a page or an email), and the privacy policy's address: `/legal/privacy` on the server, once your name is in it.
- Whether the name is free: search "Streethold" in both stores and in the trademark registers of the countries you start in.
- Testers' emails.
