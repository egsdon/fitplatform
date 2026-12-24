# Working on FitPlatform

A running app for one person and the friends they invite, being shaped for the app stores. Garmin is an option, never needed. `mobile/` is Kotlin and Compose Multiplatform (Android and
iOS), `backend/` is Spring Boot with PostgreSQL, `shared-contracts/` is what both send each other. [docs/](docs/README.md)
has the details. This repository is public: no personal details, addresses or keys in it.

## How much to test

- **App change:** run the tests of the modules it touches once. Don't open pages to take pictures of them: the look may still change. GitHub runs the
  emulator smoke test and the iOS build on every push: read the result once, and fix red with a follow-up commit.
- **Server, database, sign-in, sync or shared-contracts change:** run every test, the smoke test too, before it goes live.
  Check as much as needed. Back up the server before updating it.
- Don't run tests again that passed, or compare old and new, unless something changed or it was asked for.
- **Speed profile** (`mobile/baselineprofile`): not after each change. Record it once at the end, when optimizing.
  Drawing still has to stay cheap in every change.

## Scope

- Do what was asked. List other ideas at the end instead of building them.
- No pull requests: commit to `main` and push. Never force-push.
- Update `docs/` when what they describe changes.

## The app's words and looks

- Short, plain text: one short sentence at most, nothing said twice, no jargon.
- Dark, with orange. Movement has to mean something.
- Never show a number the app doesn't have, and never predict race times.
