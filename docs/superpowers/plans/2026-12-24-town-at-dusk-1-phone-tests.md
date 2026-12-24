# Town at dusk, step 1: two phone tests. Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Find out, on a cheap Android phone, whether the tilted town map is smooth enough and whether a loop past
loose streets is good enough, before anything of the redesign is built.

**Architecture:** A test in the backend makes a pretend runner in a real city, finds loops with the server's own
`RouteFinder`, scores them, and writes the town to a file. A small separate app (`io.fitplatform.trial`) draws that file
on a tilted MapLibre map, moves the camera by itself, and logs how many frames it drew. The results decide how the town
is drawn. All code here is thrown away.

**Tech Stack:** Kotlin 2.5, JUnit, Compose, MapLibre Compose 0.21.0, adb.

**Spec:** `docs/superpowers/specs/2026-12-24-town-at-dusk-design.md`

## Global Constraints

- Work in a worktree on branch `try/town-on-phone`, made from `origin/main`. **Never push or merge it.**
- The installed app `io.fitplatform.app` on the phone, its data and the phone's settings are not touched.
- The city is Belgrade, which the tests already use. Never write a real runner's town, name or runs into a file, a
  commit or this plan: the repository is public.
- Streets come from OpenStreetMap's public server: ask **once**, then use the saved file.
- "Loose" is under 3 days left. A street is held while 75% of its length was run in the last 30 days.
- A loop stays within 12% of the length asked for.
- Colours: yours `#FF8A4F`, ground `#14121F`, buildings `#211D30`, lamps `#FFD9A8`, nobody's `#4B4362`, others
  `#5B9FE8`, `#F28BB0`, `#F5E07A`.
- Build with `JAVA_HOME` set to Android Studio's own Java (`C:/Program Files/Android/Android Studio/jbr`).

## Review Focus

1. Every loose street is farther away than the run is long: the runner still gets a loop, through new streets.
2. A loose street is a dead end: loops leave out ways there and back, so it must not be counted as saved.
3. No connection: the streets, signs and loop still show on dark ground.
4. A long street name: two lines, then "…", never over another sign.
5. The phone is warm after minutes of moving: the map is still smooth enough.

## Files

| File | What it does |
|---|---|
| `backend/src/test/kotlin/io/fitplatform/backend/streets/TrialTown.kt` | The city's streets, a pretend runner's last 30 days, and what is loose |
| `backend/src/test/kotlin/io/fitplatform/backend/streets/LoopTrial.kt` | Scores the loops and writes `town.json` |
| `backend/src/main/kotlin/io/fitplatform/backend/streets/RouteFinder.kt` | Only if today's search isn't good enough (Task 2) |
| `mobile/trial/` | The trial app: `TownFile.kt` reads, `TownMap.kt` draws, `Frames.kt` counts, `TrialActivity.kt` starts |
| `mobile/trial/measure.ps1` | Runs every variant on the phone and prints one table |

---

### Task 1: Score today's loops past loose streets

**Files:**
- Create: `TrialTown.kt`, `LoopTrial.kt` (paths above)

**Interfaces:**
- Consumes: `StreetSource(StreetsProperties()).around(city: City): List<Street>`, `Cities().named(text, limit)`,
  `StreetMap.along/pieceAt/lines/length/street`, `RouteFinder(streets, isNew).loops(start, meters, count)`.
- Produces: `class TrialTown(val streets: List<Street>, val start: Pair<Double, Double>)` with `val map: StreetMap`,
  `val ago: Map<Int, Int>` (piece to days since it was last run), `fun held(ago: Map<Int, Int>, later: Int = 0): Set<String>`,
  `val loose: Set<String>`, `fun saved(loop: FoundRoute): Set<String>`, and
  `companion object { fun load(): List<Street> }`. `town.json` as in Step 6.

- [x] **Step 1: Make the worktree**

```bash
git fetch origin
git worktree add ../fitplatform-trial -b try/town-on-phone origin/main
```

In it, write a `local.properties` holding only the `sdk.dir` line of the user's own. Run
`./gradlew :backend:testClasses`. Expected: `BUILD SUCCESSFUL`.

- [x] **Step 2: Write the failing tests for the pretend runner**, in `LoopTrial.kt`, on the 3 by 3 km grid of
  `RouteFinderTest`

```kotlin
@Test fun `a street last run 27 days ago is loose, and one run yesterday is not`() {
    val town = TrialTown(grid, home, runs = listOf(Run(27, along("n14")), Run(1, along("e14"))))
    assertEquals(setOf("n14"), town.loose)
}

@Test fun `only what the loop really goes along is saved`() {
    val town = TrialTown(grid + deadEnd, home, runs = listOf(Run(27, along("n14")), Run(27, along("dead end"))))
    val loop = RouteFinder(town.streets) { _, _ -> true }.loops(home, 5_000.0).first()
    assertTrue("dead end" !in town.saved(loop))
}
```

- [x] **Step 3: Run them.** `./gradlew :backend:test --tests "*LoopTrial*"`. Expected: FAIL, `TrialTown` is unknown.

- [x] **Step 4: Write `TrialTown.kt`**
  - `class Run(val daysAgo: Int, val points: List<Pair<Double, Double>>)`; `TrialTown` takes `runs: List<Run>` and
    defaults to `pretend()`.
  - `held(ago, later)`: names whose pieces with `ago + later < 30` make up at least 75% of the street's length.
    `loose = held(ago) - held(ago, 3)`.
  - `saved(loop)`: the loop's line cut every 20 m, `map.along(...)`, those pieces set to 0 days, then
    `loose intersect held(that, 3)`.
  - `pretend()`: 12 runs on days 28, 27, 24, 21, 18, 15, 12, 9, 7, 5, 3 and 1, of 5, 6, 7 and 8 km in turn, each a
    loop from `start` through streets not run before, except that the runs on days 21, 15, 9 and 3 repeat the one on
    day 24. `Random(1)` picks among the loops found, so every start gives the same past each time.
  - `load()`: reads `backend/build/trial/streets.json` if it is there; otherwise asks once and saves it. The city is
    `System.getProperty("trial.town") ?: "Belgrade"`.

- [x] **Step 5: Run them again.** Expected: PASS.

- [x] **Step 6: Write the scoring test**

```kotlin
@Test fun `loops past loose streets, in a real city`() {
    // Five starts: the city's centre, and 1.5 km north, east, south and west of it. 5, 8 and 12 km each.
    val cases = starts.flatMap { s -> listOf(5_000.0, 8_000.0, 12_000.0).map { score(s, it) } }
    println(table(cases))
    write(cases[1])
    assertTrue(cases.count { it.found } >= 14, "a loop of the right length")
    assertTrue(cases.count { it.saved.isNotEmpty() } >= 12, "saves at least one street")
    assertTrue(cases.sumOf { it.saved.size } >= 2 * cases.sumOf { it.savedByNewStreets.size }, "better than today's loop")
    assertTrue(cases.all { it.millis <= 1_000 }, "quick enough to wait for")
}

@Test fun `when every loose street is too far away, the loop goes through new streets`() {
    val route = pastLoose(town, start = farCorner, meters = 5_000.0)
    assertTrue(abs(route.meters - 5_000) <= 600 && route.newMeters > 0)
}
```

  - `pastLoose(town, start, meters): FoundRoute` is today's search with other weights: `RouteFinder(streets) { street,
    m -> the piece belongs to a loose street }.loops(start, meters)`, the loop that saves most streets first. When none
    is saved, the same with `isNew` = never run.
  - `score` also keeps how many loose streets lie within `meters / 2` of the start, and how many of them are dead ends.
  - `write` saves `mobile/trial/src/main/assets/town.json`: `center`, `start`, `mine`, `often` (run on 3 days or more),
    `loose`, `nobody` (lists of lines, each a list of `[lat, lng]`), `others` (three more pretend runners who start 1 to
    2 km away: `color`, `lines`), `loop` (one line), `signs` (at most 3, soonest first: `name`, `why`, `lat`, `lng`).
    Add that folder to the worktree's `git rev-parse --git-path info/exclude` file.

- [x] **Step 7: Run it.** `./gradlew :backend:test --tests "*LoopTrial*" -i`. Expected: the table of 15 rows, and
  `town.json` is there. If the scores pass, skip Task 2. If they don't, go on with Task 2; don't lower the numbers.

- [x] **Step 8: Commit** `git commit -m "Trial: loops past loose streets"` on the trial branch.

### Task 2: Loops that head for loose streets (only if Task 1's scores fail: they passed, so this was skipped)

**Files:**
- Modify: `RouteFinder.kt`; Test: `LoopTrial.kt`

**Interfaces:**
- Consumes: `TrialTown`, `score` from Task 1.
- Produces: `fun RouteFinder.loopsPast(start: Pair<Double, Double>, meters: Double, wanted: List<Pair<Double, Double>>, count: Int = 3): List<FoundRoute>`

- [x] **Step 1: Write the failing test**

```kotlin
@Test fun `a loop heads for a loose street that no circle meets`() {
    val town = TrialTown(grid + deadEnd, home, runs = listOf(Run(27, along("dead end"))))
    val loop = finder(town).loopsPast(home, 5_000.0, wanted = listOf(middleOf("dead end"))).first()
    assertEquals(setOf("dead end"), town.saved(loop))
    assertTrue(abs(loop.meters - 5_000) <= 600)
}
```

- [x] **Step 2: Run it.** Expected: FAIL, `loopsPast` is unknown.

- [x] **Step 3: Write `loopsPast`.** Today a loop goes through three stops on a circle. Here the stops are loose
  streets:
  1. Take the 30 places in `wanted` nearest to the start.
  2. List every order of one, two or three of them. Its length is guessed as the straight lines, home and back, times
     `DETOUR`. Drop those over `meters * 1.12`.
  3. Keep the 40 with the most stops, and among equals the ones closest to `meters`.
  4. Find each one's real way with `round`, keeping ways there and back along a loose street (`route(..., turning = true)`).
     One that is too short gets one more stop, on the side away from its others, moved outwards until the length fits, as
     `loop` does.
  5. Return the best `count` within 12%, by how much of them is loose.

- [x] **Step 4: Use `loopsPast` in `pastLoose` before the other two ways, and run all of `LoopTrial`.** Expected:
  every test passes, `RouteFinderTest` too. If the scores still fail, write down which one and by how much, and go on:
  Task 5 takes it to the user.

- [x] **Step 5: Commit** `git commit -m "Trial: loops that head for loose streets"`.

### Task 3: The town on a tilted map

**Files:**
- Modify: `settings.gradle.kts` (add `include(":mobile:trial")`)
- Create: `mobile/trial/build.gradle.kts`, `mobile/trial/src/main/AndroidManifest.xml`, and in
  `mobile/trial/src/main/kotlin/io/fitplatform/trial/`: `TownFile.kt`, `TownMap.kt`, `Frames.kt`, `TrialActivity.kt`
- Test: `mobile/trial/src/test/kotlin/io/fitplatform/trial/FramesTest.kt`

**Interfaces:**
- Consumes: `town.json` from Task 1.
- Produces: `enum class Variant { FLAT, TILTED, BUILDINGS, TOWN }`;
  `class Summary(val frames: Int, val fps: Double, val p95Ms: Double, val worstMs: Double)`;
  `fun summary(stamps: List<Long>): Summary` (nanoseconds); a log line with the tag `TownTrial`.

- [x] **Step 1: Write the failing test**

```kotlin
@Test fun `frames a second and the slow ones`() {
    val even = summary(List(61) { it * 16_666_667L })
    assertEquals(60.0, even.fps, 0.1)
    val stuck = summary(List(20) { it * 20_000_000L } + (19 * 20_000_000L + 200_000_000L))
    assertEquals(200.0, stuck.worstMs, 0.1)
    assertEquals(0, summary(emptyList()).frames)
}
```

- [x] **Step 2: Set up the module and run the test.** An `android.application` module like `mobile/androidApp`, with the
  same SDK levels, `applicationId = "io.fitplatform.trial"`, the name "Town trial", the internet permission, and one
  build type to use: `release`, not minified, signed with the debug key (a debuggable build is much slower and would
  measure the wrong thing); the unit test runs on `debug`. It depends on `:mobile:designsystem`, `maplibre-compose`, the OpenGL runtime,
  `androidx-activity-compose` and `kotlinx-serialization-json`. Run `./gradlew :mobile:trial:testDebugUnitTest`.
  Expected: FAIL, `summary` is unknown.

- [x] **Step 3: Write `Frames.kt`, and run the test again.** Expected: PASS.

- [x] **Step 4: Write the map**, `@Composable fun TownMap(town: TownFile, variant: Variant, state: MapState)`
  - The style is a copy of `MapStyle.PLAIN`, with its tiles straight from
    `https://tiles.versatiles.org/tiles/osm-vector/{z}/{x}/{y}` (where the app's server already sends phones).
  - What each variant adds to the one before:

| Variant | Adds |
|---|---|
| `FLAT` | Today's map: no tilt, your streets as plain lines |
| `TILTED` | Pitch 60, zoom 15.6, bearing -20 |
| `BUILDINGS` | In the style: `fill-extrusion` from source layer `buildings`, without those marked `hide_3d`, height `["to-number",["coalesce",["get","height"],6],6]`, opacity 0.9 |
| `TOWN` | Everyone's streets, the lamps' glow (a line 14 dp wide with a blur of 10 dp under one of 3.5 dp; `often` brighter, `loose` in the lamp colour), the loop, three signs with `placedAt`, and `SkyScene` over the top 30% with a fade into the ground |

  - At pitch 60 the map never reaches its horizon, so the sky covers the map's top edge. Nothing has to be cut.
  - A sign: two lines at most, then "…", at most 160 dp wide; one that would cover another isn't shown.

- [x] **Step 5: Write `TrialActivity`.** It reads these extras: `variant`, `seconds` (0 is standing still and free to
  touch), `offline` (tiles from `http://127.0.0.1:9`, so none come), `scale` (the size of text, 1 or 2). With `seconds`
  it waits for `MapEvent.Idle`, moves the camera once along a square of 800 m so the tiles are there, then again for the
  time asked, taking a stamp at each `MapEvent.FrameRendered` of `state.events`. Then it stands still for 5 seconds and
  counts frames again. It logs one line:
  `variant=TOWN fps=.. p95=.. worst=.. still=.. ready=..` (`ready`: milliseconds from start to the first `Idle`).

- [x] **Step 6: Put it on the phone and look.**
  `./gradlew :mobile:trial:installRelease`, then
  `adb shell am start -n io.fitplatform.trial/.TrialActivity --es variant TOWN --ei seconds 0`, then
  `adb exec-out screencap -p > town.png` into the scratch folder. Expected: a tilted city with buildings, glowing
  streets, three signs and the sky. Compare it with the Town page on the design canvas, and fix what looks wrong.

- [x] **Step 7: Check the two awkward cases the same way:** `--ez offline true` (streets, signs, loop and sky on dark
  ground, no error) and `--ei scale 2` (signs stay on two lines and don't cover each other).

- [x] **Step 8: Commit** `git commit -m "Trial: the town on a tilted map"`.

### Task 4: Measure it on the phone

**Files:**
- Create: `mobile/trial/measure.ps1`

**Interfaces:**
- Consumes: the extras and the log line of Task 3.

- [x] **Step 1: Write `measure.ps1`.** Without arguments it runs the four variants three times, in turn (not one variant
  three times in a row, so that a warming phone doesn't favour the first), 6 seconds of moving each (standing still is counted in the first round only), and prints the middle
  value of each number, plus the app's memory from `dumpsys meminfo io.fitplatform.trial`. With `-Long` it runs `TOWN`
  once for 180 seconds and prints the first and the last 20 seconds. It stops with a clear message when no phone, or more
  than one, is connected. The phone's screen must be on and unlocked: it says so and waits.

- [x] **Step 2: Run it, then run it with `-Long`.** Expected: a table of four rows, then two rows.

- [x] **Step 3: Compare with these limits**, set before measuring:

| | Limit |
|---|---|
| Moving, cold and after 3 minutes | At least 30 frames a second, and 95 of 100 frames within 50 ms |
| Standing still | At most 2 frames in 5 seconds |
| First picture, tiles already on the phone | Within 2 seconds of the map's start |

- [x] **Step 4: If `TOWN` misses a limit, find out what costs it**, one change at a time, in this order: no glow, no
  buildings below zoom 15, `RenderOptions.tileLod` coarser in the distance, `maximumFps = 30`. Keep the first that meets
  all limits, and look at it again on the phone.

- [x] **Step 5: Commit** `git commit -m "Trial: measurements"`.

### Task 5: Decide, write it down, clean up

**Files:**
- Modify: `docs/superpowers/specs/2026-12-24-town-at-dusk-design.md` (on `design/town-at-dusk`, not on the trial branch)

- [x] **Step 1: Take the decision from this table**

| Result | The town is drawn by |
|---|---|
| `TOWN` meets all limits | The tilted map, as designed |
| It does so only without glow or buildings | The tilted map without them; the user sees both pictures first |
| `TILTED` misses them too | The app itself, from the streets saved on the phone (the design's way back) |

| Result | "Run this loop" is |
|---|---|
| Task 1's scores pass | Today's search with other weights |
| Only Task 2's pass | The new search |
| Neither | Shown only when a loop really saves a street; otherwise "Start". The user decides |

- [x] **Step 2: The user looks at it on the phone.** `--ei seconds 0`, to drag it around. Their word on the look counts
  as much as the numbers.

- [x] **Step 3: Write it into the design plan:** under "How the town is drawn", the phone, the numbers, the decision and
  the tilt, zoom and building height that worked; under "Left to the builder", take out what is now settled. State what
  wasn't tried: an iPhone, and battery use.

- [x] **Step 4: Clean up, once the user says so:** `adb uninstall io.fitplatform.trial`,
  `git worktree remove ../fitplatform-trial`, `git branch -D try/town-on-phone`.

---

## What comes after

Each step gets its own plan when its turn comes, so that it can use what the one before taught. Each goes out by itself.

| Step | What is in it | Needs | Done when |
|---|---|---|---|
| 2. The pieces | Colours, Barlow Semi Condensed, sign, lamp, window, stone, in `:mobile:designsystem` | Nothing | Each piece shows all its states, at normal and double text size, with a sentence for screen readers |
| 3. The server | First measure the streets answer and make it faster; then loops past loose streets, one street's page, streets a run took and saved, friends' days, names for turns | Step 1's loop decision | The streets answer no longer grows with players in other towns; every test and the smoke test pass |
| 4. Town | Town, A street, the four tabs; old pages in their new places | 1, 2, 3 | Starting takes no longer than 1.35 s; every page of today can still be reached; looked at on an iPhone too |
| 5. Running | Running and After the run | 2, 3 | A run recorded outside shows its streets and what it took |
| 6. Plan | The road of houses and windows | 2 | It works in kilometres, miles, and for workouts by time |
| 7. People | The houses, and friends' windows | 2, 3 | Only what someone shares is shown |
| 8. You and the rest | You, First open, small moments, icon and name | 4 to 7 | A new user gets from the first page to a first run |

