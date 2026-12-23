# FitPlatform privacy policy

*Draft, not yet in force. Last updated: [date of publication].*

FitPlatform is a training app for runners and other endurance athletes. It is run by [your name or company], [address] ("we"). This policy says:
- what we collect;
- why;
- who else receives it;
- how long we keep it;
- what you can do about it.

Contact: [email address].

The short version:
- We collect what you give us and what your watch recorded, to show it to you, plan your training and, if you ask, let an AI coach review it.
- We don't sell your data.
- We don't show ads, and we use no analytics or tracking.
- You can export everything or delete your account from the app at any time.

## 1. What we collect

**Your account**
- Your email address, a display name and your time zone, and if you add them a phone number and a profile picture.
- When you sign up or forget your password, the code we email you: only a scrambled form of it, with your address, for about a day. [Name the email service that delivers it.]
- Your password, stored only as a one-way hash (Argon2): we can't read it.
- Sign-in sessions, stored only as hashes.

**Your profile.** All of it is optional, and you can change or clear it at any time:
- birth date and sex;
- height and weight;
- maximum and resting heart rate, with whether each was measured, calculated or entered by you;
- units, and preferred rest days.

**Your activities.** When you import a `.FIT` file (or a ZIP of them), we keep:
- the original file;
- what it records: date and time; GPS positions (your route); speed and pace; heart rate; cadence; power; elevation; calories; the device's name and software version.

From these we calculate:
- splits, laps and best efforts;
- a simplified route outline for maps;
- training load and fitness estimates.

Calculated values are labelled as such in the app.

**Your training.** Plans you create, the workouts on your calendar, which activity completed which workout, and how they compare.

**The AI coach.** When a review runs, we keep what was sent to the language model and what it answered, and the changes it proposed. A review runs:
- when you ask for one;
- on Monday mornings, if you have an active plan.

Section 3 says exactly what the model receives.

**Garmin, if you connect it.**
- Garmin's sign-in tokens for your account, encrypted (AES-256).
- The connection's status.

Activities that arrive from Garmin are treated like imported ones. On a server set up with its owner's Garmin Personal API key, that key is kept encrypted (AES-256) until they disconnect, and used only to read their own data: the original file of each activity in their Garmin account, Garmin's number for it, and its daily health numbers.

**Friends, if you add any.** They see your name and your running points. Each of these is off until you turn it on:
- your runs of the last 14 days: day, distance and time;
- racing them: friends you share with also get the route, with both ends cut off, and your times along it;
- playing for streets, and the ranking in your town: runners there who joined see your name, and the streets you hold or your points.

Comments and cheers are seen by the runner and by the friends who see that run. A crew sees its members' names and distances of the week; a crew it battles sees only its name and how far it is to its goal.

**Push addresses.** So the app can refresh by itself when an activity arrives or is deleted, we keep the push address that Google (on Android) or Apple (on iOS) gave the app on your phone, which of the two it is, and when it was registered and last seen. The pushes say only "refresh": nothing shows on your phone.

**Technical records.**
- For 24 hours after each change you make, we keep a fingerprint of the request and our answer. This is so that a request your phone retries on a bad connection isn't carried out twice.
- [Our hosting provider may keep standard server logs, such as IP addresses and request times, for [period]. Fill in or remove.]

**On your phone.** The app keeps a copy of:
- your profile and your activity list;
- the activities you opened, so they work offline;
- its own settings, such as the theme.

Your sign-in is kept in the phone's protected storage: the Android Keystore, or the iOS Keychain. Signing out clears the copy.

**What we don't collect.**
- No location except while you record an activity, also with the screen off, or look for a route.
- No contacts or microphone, and only the photos you add yourself.
- No advertising identifiers.
- No analytics or crash-reporting tools.

## 2. Why we use it

- **To provide the service.** We use it to show your activities, records, progress and calendar, to generate and adjust training plans, and to match activities to planned workouts. This is the contract between us (these terms).
- **Your heart rate and other fitness data** may count as health data in some places, such as the EU. We process them only because you chose to import them or enter them, to provide the features above. You can delete them at any time. [Confirm the legal basis for your jurisdiction, e.g. explicit consent under GDPR Art. 9(2)(a), and whether the app must ask for it at sign-up.]
- **The AI coach** runs only on your data and only to review your training.
- **To keep the service secure and working:** the 24-hour request records, and the logs above.

We don't use your data for advertising, and we don't make decisions with legal or similar effects about you by automated means. The coach only proposes changes to your plan: nothing changes until you apply them.

## 3. Who else receives it

We don't sell or rent your data. It goes to:

- **[Hosting provider]**: runs our server and database in [region].
- **[Storage provider]**: keeps the original files in [region].

  Both act on our instructions only.
- **[AI provider: Anthropic or OpenAI]**, when a coach review runs. The language model receives:
  - your training snapshot: age, sex, height, weight, heart-rate values and zones, weekly running volumes, paces, records, race results, how closely you followed your plan, and your plan's outline;
  - your calendar for the review's weeks.

  It does **not** receive your name, email address, GPS positions or files. [Describe the provider's data retention and whether it trains on API data, from its current terms.]
- **Google (Firebase Cloud Messaging) on Android, and Apple (Apple Push Notification service) on iOS**, which deliver those pushes. They receive your phone's push address and a message that says only "refresh": no activity, name or other data of yours. On Android, the app uses Google's Firebase Messaging library to get its push address. [Describe what that library itself collects, from Google's current Firebase privacy information, e.g. the Firebase installation ID.]
- **Garmin**, if you connect it. Signing in happens on Garmin's own page; we never see your Garmin password. Garmin's own handling of your data is governed by Garmin's privacy policy. You can disconnect in the app at any time. Also remove the app's access in Garmin Connect's settings.
- **Authorities**, only when the law requires it.

[If any of these are outside your users' region, say which safeguards apply, e.g. Standard Contractual Clauses.]

## 4. How long we keep it

- **Your data:** as long as you have an account.
- **An activity you delete:** its recordings, laps and original file are removed at once. A marker with no route, place, name or measurements stays until you delete your account. It lets your other devices learn of the deletion.
- **When you delete your account** (Profile → Delete account): everything above is deleted at once from our database and file storage, and the app signs out. [Backups are kept for [period] and then deleted.]
- **Request records:** 24 hours.
- **A push address:** until you sign out on that phone, or 60 days after the phone was last seen.

## 5. Your rights and choices

From the app, at any time:
- **See and correct** your profile, activities and plans.
- **Export** everything we store about you: Profile → Export your data. You get a ZIP with your account, profile, records, plans, workouts, the coach's proposals, every request to the coach's model, your connections, the phones that get pushes (not their addresses), and each activity with its original file.
- **Delete** single activities, or your whole account.
- **Disconnect** Garmin.

You can also write to [email address]. [Depending on where you live, e.g. under the GDPR, you also have the right to restrict or object to processing and to complain to your data protection authority: [authority].]

## 6. Security

- Connections to our server use HTTPS. [Confirm once hosted.]
- Passwords and sessions are stored as hashes, and Garmin tokens are encrypted.
- Each person's data is reachable only with their own sign-in.

No system is perfectly secure. If a breach affects you, we will tell you as the law requires.

## 7. Children

FitPlatform is not meant for children under [16]. We don't knowingly collect their data. If you believe a child has an account, write to us and we will delete it.

## 8. Changes

When this policy changes, we'll update the date above and, for significant changes, tell you in the app before they take effect.
