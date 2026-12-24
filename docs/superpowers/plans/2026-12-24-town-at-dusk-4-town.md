# Town at dusk, step 4: Town, A street and the four tabs

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the app opens on your town, with the streets you are about to lose and one button that runs today's distance past them.

**Architecture:** the first page shows a still picture of the tilted map, with the streets under its buildings. Until it is
there, and without a connection, the app draws the same streets itself in the same perspective. What the sheet offers, which
signs hang and where the camera stands are plain functions with tests. The old pages move into four tabs and keep their look.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.13, MapLibre Compose 0.21 (`MapSnapshotter`), Koin, Ktor, Spring Boot.

**Spec:** [2026-12-24-town-at-dusk-design.md](../specs/2026-12-24-town-at-dusk-design.md)

## Global Constraints

- Short, plain text, one sentence at most; English, Albanian and German.
- Rest day: no loop, no street reminder in the sheet; only "Just run", drawn quietly.
- At most three loose signs, the soonest first. The loop's names are those the server says it saves, and only those.
- Pitch 60, zoom 15.6, turned by 20 degrees; buildings at half their height. The soonest sign is always in view.
- Text at twice its size works, buttons are at least 48 dp, nothing moves with less movement on.
- Nothing that isn't known: no invented streets in a town that has some; the dark town of a new account is clearly a drawing.
- The repository is public: tests use made-up places.

## Review Focus

- The loose streets lie kilometres apart: the soonest is in view, the others only if they fit.
- A server without `loose` or `left` (the live one, until it is updated): the page works, without a loop or with an unnamed one.
- No connection at the first start: the drawn town or the last one, never an empty page.
- The loop's answer comes after "Just run" was tapped, or for a length that is no longer today's: it is dropped.
- A street name with a slash, a quote or in Cyrillic opens its page.

---

### Task 1: What the app asks the server

**Files:** `mobile/domain/.../Streets.kt`, `mobile/data/.../StreetsRepositoryImpl.kt`, `FitApi.kt`; `backend/.../streets/StreetsService.kt`; tests beside them.

**Produces:** `StreetsRepository.routes(meters: Int, loose: Boolean = false)`, `street(name: String): Outcome<StreetDto>`,
`refresh(left: Boolean = true)`; `GET /streets?left=false`.

- [x] Server test: `GET /streets?left=false` has `ran` and `territory` as before and an empty `left`. Fails, then build it.
- [x] App test: `routes(5000, loose = true)` asks for `meters=5000&loose=true`; `street("Rruga A/B")` sends the name whole;
      `refresh(left = false)` keeps the `left` saved before. Fails, then build it.
- [x] Commit.

### Task 2: What the page says, as plain functions

**Files:** create `mobile/shared/.../town/Tonight.kt`, `town/Signs.kt`, `town/TiltedFrame.kt`; tests `TonightTest`, `SignsTest`, `TiltedFrameTest`.

**Produces:** `Tonight.of(home: HomeState, usualM: Int?): Tonight` (`Guided`, `Loop(meters, workout?)`, `Quiet`, `Ran`, `First`, `Unknown`),
`Tonight.usual(runs): Int?`, `Signs.pick(loose, saves): List<LooseStreetDto>`, `Signs.place(sizes, spots, room, gap): List<Offset?>`,
`TiltedFrame.at(point, density): Offset?`, `TiltedFrame.over(first, others, size): TiltedFrame`.

- [x] `TonightTest`: one case for each row of the spec's table; the usual run is the middle one of the last ten; under 2 km or over 30 km there is no loop.
- [x] `SignsTest`: the soonest always hangs; those the loop saves come before others; three at most; no two signs overlap and the first stays.
- [x] `TiltedFrameTest`: the middle of the world lands in the middle; what is farther lands higher and closer together; there and
      back gives the same place; three near signs are all in view; of two 10 km apart the first is.
- [x] Build each until it passes. Commit.

### Task 3: The town as a picture

**Files:** create `town/TownPicture.kt` (the still map with the streets under its houses, the same drawn, sky, signs), `town/DarkTown.kt`
(the drawing before there is a town; its lamps go on one by one while the streets are looked up). Modify `MapPictures.kt`, `MapStyle.kt` (houses).

- [x] On the emulator, once: a point drawn by `TiltedFrame` lies on the same crossing in the picture, within 3 dp.
- [x] Commit.

### Task 4: The Town page

**Files:** create `town/TownViewModel.kt`, `town/TownScreen.kt`; slim down `home/HomeViewModel.kt`; delete `home/HomeScreen.kt`. Test `TownViewModelTest`.

- [x] Test: the saved town shows before the server answers; the loop is asked once for each length and set of loose streets; an
      answer for another length is dropped; `run()` hands the loop to the recorder.
- [x] Commit.

### Task 5: A street

**Files:** create `town/StreetScreen.kt`, `town/StreetViewModel.kt`. Test `StreetViewModelTest`.

- [x] Test: lamps from `days`; the one that goes out next is `days.last()` only for a street of yours; the way there leads to the area that has the street.
- [x] Commit.

### Task 6: Four tabs

**Files:** `App.kt`, `FriendsScreen.kt` (People, with the climb), `ProgressScreen.kt` (You, with your picture, settings and last night),
`CalendarScreen.kt` (record button, race), `TerritoryScreen.kt` (your town, no round "i"), `SmokeTest.kt`, `SmokeUITests.swift`, `Journeys.kt`.

- [x] A strip on every page while recording leads back to it.
- [x] The smoke test walks the new tabs and passes on the emulator.
- [x] Docs, the spec's list of what is built, unused texts removed. Commit.
