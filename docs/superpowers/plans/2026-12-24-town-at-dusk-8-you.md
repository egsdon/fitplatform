# Town at dusk 8: You, First Open, Small Moments Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** You is a night sky with a star for every run of the year; a new runner starts in a dark town with one lamp; the
widget, the notes and the app icon speak the same language.

**Architecture:** `YearSky.kt` turns the runs on the phone into stars and the months into a skyline, without any drawing;
`YouScreen.kt` draws them on `YearViewModel`'s years. Today's Progress page moves, as it is, to a page of its own: Body.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Glance (widget).

**Spec:** [Town at dusk](../specs/2026-12-24-town-at-dusk-design.md), "You", "First open", "Small moments"

## Global Constraints

- Short, plain text, one short sentence at most, nothing said twice, in en, sq and de.
- Never a number the app doesn't have. The skyline is the months' distances, not decoration.
- Drawing stays cheap: a year of 400 runs is one pass over a list.

## Review Focus

- A run after midnight and one at midday are both on the sky; the clock is that of where it was run.
- No run at all, one run, 400 runs; a year without a run between two with.
- Two stars close together: the finger gets the nearest.
- A screen reader can't tap a star: the page says the total, and every run is in "Your runs".
- Text at twice its size: months and hours don't run into each other.

### Task 1: The year as stars

**Files:** Create `shared/progress/YearSky.kt`; Modify `YearViewModel.kt` (`YearState.sky`); Test `YearSkyTest.kt`

**Interfaces:** Produces `RunStar(id, x, y, size, month, meters)`, `YearSky(stars, months: List<Float>, longest: RunStar?)`,
`yearSky(runs, year, zone): YearSky`, `YearSky.at(x, y, reach): RunStar?`

- [x] The tests of `YearSkyTest` fail, then pass

### Task 2: The page, and Body

**Files:** Create `shared/progress/YouScreen.kt`; Modify `ProgressScreen.kt` (Body), `App.kt` (`BodyRoute`, `ShoesRoute`), texts,
the walk-through on Android and iOS

- [x] Stars, skyline, years by a swipe or a tap; records as stones; Body, Trophies, Shoes; the rest as rows
- [x] The walk-through goes over Body for the running chart
- [x] Looked at once: with runs, without, twice the text size
- [x] Commit

### Task 3: The first open

- [ ] The dark town with one lamp and its line before the sign-up, once
- [ ] Commit

### Task 4: Small moments

- [ ] Widget with a crooked sign, notes that name the street, the run on the lock screen, the app icon
- [ ] Commit
