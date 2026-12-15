# Legal drafts

Drafts of the documents the app stores and Garmin's developer program ask for. They describe what the code does as of 15 Dec 2026, and nothing else. They are not legal advice. Have them reviewed for your jurisdiction before you publish them.

| File | What it is | Where it's needed |
|---|---|---|
| [privacy-policy.md](privacy-policy.md) | What is collected, why, who receives it, how long it's kept, your rights | Google Play, the App Store, Garmin's Starter application: each wants a public URL |
| [terms.md](terms.md) | Terms of use, including that the coach isn't medical advice | The stores recommend it; the apps can link to it from sign-up |

## What you fill in

Everything in `[square brackets]` is yours to decide:
- who runs the service (a person or a company) and how to reach you;
- your country and the law that applies;
- the minimum age;
- your hosting, storage and AI providers, and where they keep data;
- how long backups are kept.

Search both files for `[` to find every place.

## Keep them true

These documents describe the code. When the code changes what it collects or who receives it, they change in the same pull request. Changes that need an update:
- push notifications;
- activities from Garmin;
- a new AI provider;
- analytics or crash reporting (there is none today).

## Publishing

Any static page works, for example GitHub Pages from this repository or a page on your own domain. Then:
- put the URL in both store listings and in the Garmin application;
- send it to me, and I'll add it to the apps' sign-up screen and Profile.
