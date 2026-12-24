# Town at dusk, step 3: the server

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A streets answer that doesn't grow with players in other towns, and what Town, A street, Running, After the run
and People need from the server.

**Architecture:** What a run did in its town is worked out once and kept (`run_streets`). Which town someone plays in is
kept too (`runner_town`), so that only players of the same town are looked at. Everything new is worked out from those.

**Tech Stack:** Kotlin, Spring Boot, `JdbcClient`, Flyway, embedded PostgreSQL in tests.

**Spec:** [2026-12-24-town-at-dusk-design.md](../specs/2026-12-24-town-at-dusk-design.md), "What the server has to add"

## Global Constraints

- What others may see doesn't change: nothing near where a run starts or ends, and nobody else's days.
- New fields have defaults, so that the apps people have today go on working.
- Shared-contracts, server and database change: every test and the smoke test run before it goes live, and the server is
  backed up first. Going live is not part of this plan.
- `backend/openapi.json` matches the code (`./gradlew :backend:updateOpenApi`).

## Review Focus

1. A player's newest run is the first in another town: they leave this town's players at once.
2. A run is deleted: what it held, took and saved goes with it.
3. The same name on two streets far apart: they count as one, as they do today.
4. A loop that touches a loose street only at a corner: not named as saved.
5. A friend who stops sharing runs: no days, not "no runs".

## Measured first, 24 Dec 2026

A pretend town with 2,000 streets, 15 players with 60 runs each, on the computer this was written on. The first answer is
the first after the server starts, and the first of each day.

| | First answer | The next ones | After someone's run |
|---|---|---|---|
| 15 players in town | 2.9 to 3.9 s | 24 to 32 ms | 281 to 385 ms |
| The same, and 150 in another town | 21.8 s | 62 ms | 296 ms |

Two causes: every player anywhere is worked out, and each time from every recording they ever made.

**Limits for after:** the 150 elsewhere make no difference, and the first answer of a day takes under 0.5 s.

**After tasks 1 and 2,** with 16 players in town (`SPEED=1 ./gradlew :backend:test --tests "*StreetsSpeedTest" -i`):

| | After a restart | The next ones | After someone's run | A new day |
|---|---|---|---|---|
| 16 players in town | 0.46 s | 1 ms | 27 ms | 72 ms |
| The same, and 150 in another town | 0.16 s | 1 ms | 25 ms | 69 ms |

The very first answer reads every recording of the players in town once: 1.7 s. A third cause turned up on the way: what
is hidden near a door was looked for in the whole town, not nearby (`StreetMap.around`, 1.13 ms, now 0.16 ms).

---

### Task 1: What a run did in town is worked out once

**Files:** Create `backend/src/main/resources/db/migration/V44__run_streets.sql`; modify `StreetsService.kt`,
`ActivityRepository.kt` (`softDelete`); test `StreetsApiTest.kt`.

**Interfaces:** Produces `class RunStreets(val pieces: Set<Int>, val ends: List<Pair<Double, Double>>)`,
`StreetsRepository.passed(runs: Collection<UUID>, cityId: String, since: Instant): Map<UUID, RunStreets>`,
`StreetsRepository.savePassed(run: UUID, cityId: String, since: Instant, passed: RunStreets)`.

- [x] **Step 1: Failing test** `what a run did in town is worked out once, and goes with it`: after one answer `run_streets`
  has a row for the run; the recording's GPS is then taken out of `activity_stream`, a new `StreetsService` gives an equal
  answer; after deleting the run there is no row.
- [x] **Step 2: Run it.** `./gradlew :backend:test --tests "*StreetsApiTest"`. Expected: FAIL, no table `run_streets`.
- [x] **Step 3: Build it.** Table `run_streets(activity_id uuid primary key references activity on delete cascade, city_id
  text, since timestamptz, pieces integer[], ends double precision[])`. A row with another `city_id` or `since` counts as
  missing and is replaced. `work()` reads all of a person's rows at once and only loads recordings without one.
- [x] **Step 4: Run all of `*streets*`.** Expected: PASS. **Step 5: Commit.**

### Task 2: Only players of the same town

**Files:** `V44__run_streets.sql` (also `runner_town`), `StreetsService.kt`, `ActivityRepository.kt`, `TownPlay.kt`; test
`StreetsApiTest.kt`.

**Interfaces:** Produces `StreetsRepository.players(cityId: String): List<PlayerRow>` with
`class PlayerRow(val id: UUID, val name: String, val timezone: String, val city: String?, val changed: Long)`,
`StreetsRepository.movedTo(id: UUID, cityId: String, changed: Long)`, `JdbcClient.townUnknown(userId: UUID)`, and
`StreetsService.players(cityId: String): List<PlayerRow>` for TownPlay too.

- [x] **Step 1: Failing test** `players of other towns are not looked at, until they run here`: Ben plays and his runs start in
  another town; after Ana's answer `players(belgrade)` holds only Ana; once most of Ben's runs start in Belgrade he is
  among Ana's others.
- [x] **Step 2: Run it.** Expected: FAIL, `players` not defined.
- [x] **Step 3: Build it.** `runner_town(user_id uuid primary key references user_account on delete cascade, city_id text,
  changed bigint not null)`, an index on `city_id`, filled with everyone who has a run and no town. Storing or deleting a
  run sets `city_id` to null and `changed` to `nextval('sync_seq')`. `players` gives those who share with this `city_id` or
  none; the service works out the town of the latter and saves it only where `changed` is still the same.
- [x] **Step 4: Others from their last 37 days only.** One query for the runs of all players, one for their `run_streets`.
  The answer against others is kept until a run, a day, a player or a block changes.
- [x] **Step 5: Run `*streets*` and `*rank*`,** then measure as above. Expected: PASS, and both limits kept. Write the
  numbers into the table. **Step 6: Commit.**

### Task 3: Loose streets, and a loop that saves them

**Files:** `StreetsDtos.kt`, `StreetsService.kt`, `RouteFinder.kt`; tests `StreetsApiTest.kt`, `RouteFinderTest.kt`.

**Interfaces:** Produces

```kotlin
/** A street you hold and could lose. [at]: its place nearest to where you usually start. */
data class LooseStreetDto(val name: String, val daysLeft: Int, val threat: String? = null, val lat: Double, val lng: Double)
// TerritoryDto: + val loose: List<LooseStreetDto> = emptyList()   soonest first
// StreetRouteDto: + val saves: List<String> = emptyList()         soonest first
// GET /streets/routes?meters=8000&loose=true
```

"Hold" is one thing everywhere from here on: three quarters of the street is yours, as `territory.names` counts it.

- [ ] **Step 1: Failing tests** `a street about to go is loose, and a loop that saves it says so`: a run 28 days ago gives one loose
  street with `daysLeft` 1; a loop with `loose=true` has its name in `saves`; a run two days ago gives none, and the loop
  goes through new streets with `saves` empty. `a rival one run away makes a street loose`.
- [ ] **Step 2: Run them.** Expected: FAIL, `loose` not defined.
- [ ] **Step 3: Build it.** Saved is worked out as if the loop were run today: its points every 10 m through
  `StreetMap.along`, then the same rules again. Loops are those of `RouteFinder` with the loose streets as the new ones,
  most saved first; when none saves anything, the loops through new streets.
- [ ] **Step 4: Run `*streets*`.** Expected: PASS. **Step 5: Commit.**

### Task 4: Names along a route

**Files:** `StreetsDtos.kt`, `RouteFinder.kt`, `StreetsService.kt`; test `RouteFinderTest.kt`.

**Interfaces:** Produces `data class RouteStreetDto(val fromM: Int, val name: String?)` and
`StreetRouteDto.streets: List<RouteStreetDto> = emptyList()`: each street from where the route comes onto it.

- [ ] **Step 1: Failing test** `a route names its streets in order`: round one block of a named grid gives four names, the first
  from 0 m, the others from each corner, to within 1 m.
- [ ] **Step 2: Run it** (FAIL). **Step 3: Build it** from the edges in `RouteFinder.route`. **Step 4: Run** (PASS).
  **Step 5: Commit.**

### Task 5: One street

**Files:** `StreetsDtos.kt`, `ApiPaths.kt` (`STREET = "$BASE/streets/street"`), `StreetsService.kt`; test `StreetsApiTest.kt`.

**Interfaces:** Produces `GET /streets/street?name=`, 404 for a name the town doesn't have:

```kotlin
data class StreetDto(
    val name: String, val lines: List<String>, val meters: Int,
    /** How many days ago you ran it, 0 to 29, soonest first: 50 m of it at least, or half of a short one. */
    val days: List<Int> = emptyList(),
    val yours: Boolean = false, val daysLeft: Int? = null,
    /** Whose most of it is, when it isn't yours, and on how many more days you have to run it. */
    val owner: String? = null, val slot: Int? = null, val needs: Int = 0,
    /** Who could take it from you soonest, and on how many days they would have to run it. */
    val rival: String? = null, val rivalNeeds: Int? = null,
)
```

- [ ] **Step 1: Failing test** `a street tells your days, and of others only how many runs decide it`: Ana ran it 1 and 3 days ago,
  Ben 2 days ago: hers has `days` [1, 3], `yours`, `rival` Ben, `rivalNeeds` 1; his has `days` [2], `owner` Ana, `needs` 1
  and no days of hers; an unknown name is 404.
- [ ] **Step 2: Run it** (FAIL). **Step 3: Build it.** **Step 4: Run** (PASS). **Step 5: Commit.**

### Task 6: What a run took and saved

**Files:** `StreetsDtos.kt`, `ApiPaths.kt` (`RUN_STREETS = "$BASE/streets/runs/{id}"`), `StreetsService.kt`; test
`StreetsApiTest.kt`.

**Interfaces:** Produces `GET /streets/runs/{id}`, 404 for a run that isn't yours:

```kotlin
data class TakenStreetDto(val name: String, val meters: Int, /** Who had it; null when it was nobody's. */ val from: String? = null)
/** The largest first. Empty for a run of more than [TerritoryNewsDto.DAYS] days ago. */
data class RunStreetsDto(val took: List<TakenStreetDto> = emptyList(), val saved: List<String> = emptyList())
```

- [ ] **Step 1: Failing test** `a run tells the streets it took and those it saved`: Ben's run takes Ana's street (`from` Ana to him);
  a run 28 days ago and one today: today's `saved` has the street, `took` is empty; someone else's run is 404.
- [ ] **Step 2: Run it** (FAIL). **Step 3: Build it:** who holds each piece after the runs up to this one and without it, seen on
  its day, as `news` does for areas. **Step 4: Run** (PASS). **Step 5: Commit.**

### Task 7: The days friends ran this week

**Files:** `FriendDtos.kt`, `FriendsService.kt`; test `FriendsApiTest.kt`.

**Interfaces:** Produces `FriendDto.days: List<Int>? = null`: 1 for Monday to 7, in their own time zone; null for a friend
who doesn't share runs. Runs taken out of the feed don't count.

- [ ] **Step 1: Failing test** `friends' days this week, and curtains for who doesn't share`. **Step 2: Run it** (FAIL).
  **Step 3: Build it** with one query for all of them. **Step 4: Run** (PASS). **Step 5: Commit.**

### Task 8: Docs and every test

- [ ] **Step 1:** `./gradlew :backend:updateOpenApi`; `docs/02-data-model.md` (V44), `docs/03-api-contracts.md`, the design's
  "What the server has to add".
- [ ] **Step 2: Every test:** shared-contracts, backend and all app modules. Expected: 0 failed.
- [ ] **Step 3: The smoke test** on the emulator against `:backend:uiTestServer`. Expected: PASS.
- [ ] **Step 4: Commit.** Going live comes after, with a backup first.

## For step 4

The answer is 468 KB for this town, half of it the streets not run yet, which Town draws from the map's own data. Town
should ask for an answer without them.
