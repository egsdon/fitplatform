# Town at dusk, step 5: Running and After the run

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** while you run, the page is a road that moves as fast as you do; when you are done, your new sign swings in over the town.

**Architecture:** the road is a drawing in `:mobile:designsystem` that knows nothing of runs. What stands on it (the next stone,
the one you race, the bend before a turn) is worked out by plain functions with tests. The recorder learns the names of a
route's streets. After a run a new page takes the place of the sheet over the run's page.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform 1.13, Koin, Ktor.

**Spec:** [2026-12-24-town-at-dusk-design.md](../specs/2026-12-24-town-at-dusk-design.md), "Running" and "After the run"

## Global Constraints

- Distance first and largest, then pace, time, and heart rate with a strap (without one the average pace, as today).
- The road moves only while recording, at the runner's own speed; it stops on a pause, and never moves with less movement on.
- No made-up houses beside the road, though the picture has some: only the stone, the light and the turn are known.
- Voice, safety link, workout steps, races and today's map keep working. Before the start the page stays as it is.
- Pause is the largest button. Buttons are at least 48 dp. Text at twice its size scrolls; the buttons stay in view.
- Short words in English, Albanian and German.

## Decided here

- **Lock** is in the picture but not in today's app: a small one is built. It covers the page until "Hold to unlock" is held;
  a screen reader unlocks with a double tap.
- **The one behind you** is a glow at the foot of the road.
- A run from a watch keeps its greeting; its "See it" opens the new page.

## Review Focus

- The server has no streets for a run (the live one, until it is updated; or none changed): the page is whole without them.
- A run far from your town, a run of 200 m and one of 42 km: the picture shows the run.
- A recording that broke off with a loop: the turns still have their names.
- A route without names (a friend's run, a way to an area): "Left in 120 m", as today.
- Finished without a connection: the numbers are there, and that it waits.

---

### Task 1: Turns with names

**Files:** `record/Way.kt`, `record/RunRecorder.kt`, `town/TownViewModel.kt`, `streets/StreetRoute.kt`, Koin. Tests `WayTest`, `RecordTest`, `TownViewModelTest`.

**Produces:** `@Serializable class WayPlan(line, streets: List<RouteStreetDto>, saves: List<String>)`, `WayTurn.street: String?`,
`WayState.saves: Set<String>`, `RunRecorder.followWay(plan: WayPlan?)`.

- [x] `WayTest`: a turn has the name of the street that begins there; none where the route has none.
- [x] `RecordTest`: a recording broken off comes back with the names.
- [x] Build it. Commit.

### Task 2: The road

**Files:** create `designsystem/Road.kt`, `designsystem/RoadSign.kt`, `record/RoadAhead.kt`. Tests `RoadTest`, `RoadAheadTest`.

**Produces:** `nearness(share: Float): Float` (0.06 a whole unit away, 1 where you are), `Road(speed, horizon…)`,
`RoadSign(title, …)`, `RoadAhead.of(RecordState, UnitSystem): RoadAhead(stone, stoneIn, rivalIn, bend)`.

- [x] `RoadAheadTest`: at 3.42 km stone 4 is 0.58 away; in miles stone 3; on 5.00 stone 6; a friend 10 s behind you at 3 m/s is
      behind, one ahead is ahead; no bend farther than 120 m from a turn, most of it at the turn, none on a pause off the route.
- [x] Build it. Commit.

### Task 3: The running page

**Files:** `record/RecordScreen.kt`, `record/RecordChoices.kt`, create `record/RunningPage.kt`. Icon `Map`.

- [x] Road, numbers, signs, lock and map; the paused page; what waits for a connection shows its numbers.
- [x] Commit.

### Task 4: After the run

**Files:** create `activities/AfterRunScreen.kt`, `activities/AfterRunViewModel.kt`; `activities/Arrived.kt`, `ActivityDetailScreen.kt` (the sheet goes),
`App.kt`; `StreetsRepository.ofRun(id)`; `TiltedFrame.around(line)`, `TownShape.Empty`. Tests `AfterRunTest`, `TiltedFrameTest`, data test.

- [x] Test: the numbers are there before the server answers; the largest street taken is the sign, the others a list; without
      any, no ceremony; an answer that fails changes nothing.
- [x] `TiltedFrameTest`: runs of 200 m, 10 km and 42 km lie inside the picture.
- [x] Smoke test records a run and lands on the new page.
- [x] Docs and the spec. Commit.
