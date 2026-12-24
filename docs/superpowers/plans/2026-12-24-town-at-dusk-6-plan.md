# Town at dusk 6: Plan Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** The week on Plan is a street of seven houses, with the coming weeks up the road.

**Architecture:** `WeekStreet.kt` turns a `CalendarWeek` into seven plots and the coming weeks into small streets, without
any drawing; `WeekStreetTop.kt` draws them with the pieces of step 2 (`House`, `ClockHouse`, `LowHouse`, `RestTree`).
`CalendarScreen` keeps its month, race, advice and start of a plan.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform.

**Spec:** [Town at dusk](../specs/2026-12-24-town-at-dusk-design.md), "Plan"

## Global Constraints

- Short, plain text, one short sentence at most, nothing said twice, in en, sq and de.
- Never a number the app doesn't have; a missed workout stays dark, without a word about it.
- Drawing stays cheap. Every day can be found with a finger and a screen reader.

## Review Focus

- A marathon's house next to a rest day: the street grows, nothing is cut off.
- Text at twice its size: the days' names and numbers still fit under the houses.
- A run and gym on one day: the run is the house, both are in the day's sheet.
- A run on a rest day, and a rest day before the plan starts.
- A week that isn't saved on the phone.

### Task 1: What the week and the coming weeks are

**Files:** Create `shared/calendar/WeekStreet.kt`; Modify `CalendarViewModel.kt`; Test `WeekStreetTest.kt`, `CalendarTest.kt`

**Interfaces:** Produces `sealed interface Plot { Run(plannedM: Double?, ranM: Double); Timed(seconds: Int, done: Boolean);
Other(sport: Sport, done: Boolean); Rest; Nothing }`, `StreetDay(date, plot, time: HouseTime, day: CalendarDay?)`,
`weekStreet(monday, week, today, plan): List<StreetDay>`, `AheadWeek(monday, days: List<Float>, race: Int?, volume: UiText?)`,
`upTheRoad(s: CalendarUiState): List<AheadWeek>`, `litWords(week, today, units): UiText?`

- [x] The tests of `WeekStreetTest` fail, then pass
- [x] The four weeks after the one on screen are fetched and saved with it

### Task 2: The page

**Files:** Create `shared/calendar/WeekStreetTop.kt`; Modify `CalendarScreen.kt`, `Windows.kt` (`Windows.high`), texts

- [x] The street on top, a tap on a day opens its sheet; today with Start; "Up the road", a tap opens that week
- [x] The month and the plan's page one tap away; without a plan a street of the runs done, above the start of a plan
- [x] The trail with its stops goes; tests of the modules, the walk-through's tags kept
- [x] Looked at once: a plan's week, a week without a plan, twice the text size
- [x] Commit
