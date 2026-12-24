# Fitness Platform: design proposal

Cross-platform (Android + iOS) running and training app with a Spring Boot backend, deep Garmin integration and an AI coach.

**Status:** approved; **Phase 1 (foundation) is implemented**: verified end to end on Android; on iOS it compiles and passes its tests in CI but has not been launched yet. See the [Phase 1 status](05-roadmap.md#phase-1-status-13-dec-2026) and the [root README](../README.md) for how to run it. Sections marked "proposal" describe later phases.

| # | Document | Covers (brief §12) |
|---|---|---|
| 1 | [Architecture](01-architecture.md) | Architecture, technology choices, module boundaries |
| 2 | [Data model](02-data-model.md) | Database schema |
| 3 | [API contracts](03-api-contracts.md) | Backend REST contracts, workout definition format |
| 4 | [Garmin integration](04-garmin-integration.md) | Garmin access, limitations and integration design |
| 5 | [Roadmap](05-roadmap.md) | Phases, tests and exit criteria per phase |
| 6 | [What only you can provide](06-your-part.md) | Keys, accounts, files and checks the project waits on, and where each goes |
| | [Legal pages](legal/README.md) | Terms, privacy policy, community rules: what the server shows |
| | [Store listings](store/listing.md) | Store text and the stores' privacy answers |

## Decisions needed before or during Phase 1

1. **Garmin Starter application.** Publishing workouts to the Garmin calendar (the core goal) needs the Training API, which only the approved Starter/Enterprise tiers include. Starter is meant for organizations: you'll need an entity name, a privacy policy URL, a business model and expected user numbers. Will you apply, and as which organization?
2. **iOS build route.** You're on Windows, and iOS builds need macOS + Xcode. Do you have a Mac, or should iOS run only in GitHub Actions macOS CI for now? (Real-device testing or TestFlight also needs an Apple Developer account.)
3. **Two schema deviations** (data model §2.2): track points stored as columnar streams, and workout steps stored as a JSONB definition. Both keep the brief's domain types. OK?
4. **Maps:** decided 13 Dec 2026: MapLibre with OpenFreeMap tiles instead of Mapbox. Open source, no account, key or billing. Since 24 Dec 2026 in the Shortbread layout, the server's own for its region and VersaTiles' elsewhere, so only OpenStreetMap is named (architecture §1.2).
5. **Hosting** for the backend (needed once Garmin push webhooks are live). This can wait until Phase 3; a tunnel covers development.

## Biggest risks

| Risk | Mitigation |
|---|---|
| Starter approval delayed or refused → no Training API | Apply in week 1. Phases 1–4 and 6 don't depend on it. The app's own calendar stays fully functional, and publishing is shown as "not available" rather than faked. |
| Starter has no history backfill | FIT/ZIP import from a Garmin Connect data export |
| Garmin Training API gaps (sports, targets, no completion link, update semantics) | Capability table in the converter that reports unsupported features; matching via FIT `wkt_step_index` |
| iOS regressions unseen on Windows | macOS CI on every PR; iOS check in every phase's exit criteria |
| AI coach hallucinating metrics | Deterministic snapshot with provenance tags, schema-validated output, plan-engine guardrails, user approval |
