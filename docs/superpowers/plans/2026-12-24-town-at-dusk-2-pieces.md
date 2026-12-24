# Town at dusk, step 2: the pieces. Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Build the pieces every new page is made of: colours, lettering, sign, lamp, window and stone.

**Architecture:** All of it lives in `:mobile:designsystem`. What a piece shows is worked out by small plain functions with
tests; drawing it is a composable on top. A page in the test app shows every piece in every state, so that they
can be looked at on a phone before any page uses them.

**Tech Stack:** Kotlin 2.5, Compose Multiplatform 1.13.

**Spec:** `docs/superpowers/specs/2026-12-24-town-at-dusk-design.md`, "The pieces"

## Global Constraints

- Colours: you `#FF8A4F`; ground and text on orange `#14121F`; sheets `#211D30`; text `#FBF3EC`, quiet `#B0A9C2`; lit windows
  and lamps `#FFD9A8`; others `#5EA1E9`, `#F28BB0`, `#F5E07A`; nobody's `#4B4362`. Text on any of them has a contrast of at
  least 6.7 to 1.
- Outfit stays for words. Barlow Semi Condensed (600 and 700) is for signs and large numbers only.
- Every picture is also words: a piece takes its sentence for screen readers from the page, which has the translations.
  `:mobile:designsystem` holds no words of its own.
- Movement means something, happens once, and is skipped when the phone is set to less movement. Nothing moves for ever.
- What can be tapped is at least 48 dp high. Everything works with text at twice the size.
- No page of today changes, except the colours of others on the territory map (Task 1).
- Commit to `main` only when the user says so; until then on `design/town-at-dusk`. The user's own edit in
  `gradle.properties` is never committed.

## Review Focus

1. A street name in letters Barlow doesn't have (Greek, Cyrillic, Arabic): the phone's own font takes over, no empty boxes.
2. One very long word as a street name, at twice the text size: it breaks or ends in "…", inside the sign.
3. A run longer than planned, or a hair short of a kilometre (4.98 of 5): extra windows are lit, and 4.98 counts as 5.
4. Miles: a window is a mile, and a marathon still fits.
5. Less movement is on: a swinging sign and a blinking lamp are at once as they end.

## Files

| File in `mobile/designsystem/src/commonMain/kotlin/io/fitplatform/designsystem/` | What it does |
|---|---|
| `TownColors.kt` | Whose is what, by colour |
| `SignType.kt` | The lettering of signs and large numbers |
| `StreetSign.kt` | The sign in its four states, and its swing |
| `Lamps.kt` | Thirty days as lamps |
| `Windows.kt` | A distance as windows, and a house of them |
| `Stone.kt` | A distance on a stone |

Tests go beside those of today, in `commonTest`.

---

### Task 1: Colours and lettering

**Files:**
- Create: `TownColors.kt`, `SignType.kt`, `composeResources/font/barlow_semi_condensed_semibold.ttf` and `_bold.ttf`,
  `mobile/designsystem/licenses/BarlowSemiCondensed-OFL.txt`
- Modify: `mobile/shared/src/commonMain/kotlin/io/fitplatform/shared/streets/TerritoryScreen.kt:216`
- Test: `TownColorsTest.kt`

**Interfaces:**
- Produces: `object TownColors { val Yours; val Lamp; val Nobody; val Ink; val Others: List<Color>; fun textOn(color: Color): Color }`;
  `class SignType(val name: TextStyle, val why: TextStyle, val number: TextStyle)`; `@Composable fun signType(): SignType`

- [x] **Step 1: Write the failing test**

```kotlin
@Test fun wordsReadOnEverySign() {
    for (c in listOf(TownColors.Yours, TownColors.Lamp, TownColors.Nobody) + TownColors.Others) {
        assertTrue(contrast(c, TownColors.textOn(c)) >= 6.7f, "$c")
    }
}
@Test fun othersAreThreeDifferentColours() = assertEquals(3, TownColors.Others.toSet().size)
```

  `contrast` is a helper in the test, from `Color.luminance()`: (lighter + 0.05) / (darker + 0.05).

- [x] **Step 2: Run** `./gradlew :mobile:designsystem:testAndroidHostTest`. Expected: FAIL, `TownColors` is unknown.
- [x] **Step 3: Write `TownColors`.** `Yours` is `FitColors.Accent` and `Lamp` is `FitColors.Done`: the same values, so
  no second copy. `textOn` gives `Ink` on light colours and `FitColors.White` on `Nobody`.
- [x] **Step 4: Run it again.** Expected: PASS.
- [x] **Step 5: Add the font** from `github.com/google/fonts`, folder `ofl/barlowsemicondensed`: SemiBold (110 KB), Bold
  (112 KB) and `OFL.txt`. `signType()`: name 17/19 sp bold, why 13/16 sp semibold, number 56/58 sp bold with figures of equal
  width (`fontFeatureSettings = "tnum"`).
- [x] **Step 6: Use `TownColors.Others` for `Players`** in `TerritoryScreen.kt`, and run
  `./gradlew :mobile:shared:testAndroidHostTest`. Expected: PASS.
- [x] **Step 7: Commit** `git commit -m "Town colours and the lettering of signs"`.

### Task 2: The sign

**Files:** Create `StreetSign.kt`; Test: `StreetSignTest.kt`

**Interfaces:**
- Consumes: `TownColors`, `signType()`
- Produces: `sealed interface SignState { data object Yours; data object Loose; data class Theirs(val color: Color); data object Nobody }`;
  `fun tilt(state: SignState): Float`;
  `@Composable fun StreetSign(name: String, state: SignState, modifier: Modifier = Modifier, why: String? = null, new: Boolean = false, onClick: (() -> Unit)? = null)`

- [x] **Step 1: Write the failing test**

```kotlin
@Test fun onlyALooseSignHangsCrooked() {
    assertEquals(7f, tilt(SignState.Loose))
    for (s in listOf(SignState.Yours, SignState.Nobody, SignState.Theirs(TownColors.Others[0]))) assertEquals(0f, tilt(s))
}
```

- [x] **Step 2: Run the module's tests.** Expected: FAIL, `SignState` is unknown.
- [x] **Step 3: Write it.** What was right on the phone in step 1 is kept:
  - A plate with 5 dp corners, a 1 dp inner line 3 dp from the edge, and a 4 dp screw at the left and the right. 220 dp
    wide at most. The name takes two lines at most, then "…"; `why` stands under it on one line.
  - `Loose` has only its left screw and hangs from it by 7 degrees, turned around that screw.
  - `Nobody` has no fill and a dashed edge in `#4B4362`, with its words in the quiet colour on the ground.
  - `new`: swings in once from -14 degrees and settles in 700 ms. With less movement on it is there at once.
  - A screen reader reads name and `why` as one thing; with `onClick` it is a button of at least 48 dp.
- [x] **Step 4: Run the tests.** Expected: PASS.
- [x] **Step 5: Commit** `git commit -m "The street sign"`.

### Task 3: Lamps

**Files:** Create `Lamps.kt`; Test: `LampsTest.kt`

**Interfaces:**
- Produces: `class Lamp(val daysAgo: Int, val lit: Boolean, val next: Boolean)`;
  `fun lamps(ran: Set<Int>, next: Int?, days: Int = 30): List<Lamp>` (today first; `next` is the day whose lamp goes out next, as the server says);
  `@Composable fun LampStreet(lamps: List<Lamp>, tonight: Boolean, description: String, modifier: Modifier = Modifier)`

- [x] **Step 1: Write the failing test**

```kotlin
@Test fun aLampForEachDayAndTheOneThatGoesNext() {
    val all = lamps(ran = setOf(0, 4, 29), next = 29)
    assertEquals(30, all.size)
    assertEquals(listOf(0, 4, 29), all.filter { it.lit }.map { it.daysAgo })
    assertEquals(listOf(29), all.filter { it.next }.map { it.daysAgo })
}
@Test fun daysOutsideTheStreetAreLeftOut() = assertEquals(0, lamps(ran = setOf(30, -1), next = 30).count { it.lit || it.next })
```

- [x] **Step 2: Run the module's tests.** Expected: FAIL, `lamps` is unknown.
- [x] **Step 3: Write it.** A street going away from the eye: lamps left and right in turn, today's nearest and largest,
  each further one 0.93 times as large. Lit ones are `Lamp` with a soft light under them, dark ones only a post in
  `#4B4362`. The next one has a ring. With `tonight` it blinks three times as the page opens and then stays half lit; with
  less movement it is half lit at once. Drawn once and kept (`drawWithCache`).
- [x] **Step 4: Run the tests.** Expected: PASS. **Step 5: Commit** `git commit -m "Thirty days as lamps"`.

### Task 4: Windows and houses

**Files:** Create `Windows.kt`; Test: `WindowsTest.kt`

**Interfaces:**
- Produces: `class Windows(val count: Int, val lit: Int, val columns: Int)`;
  `fun windows(plannedM: Double?, ranM: Double, miles: Boolean): Windows`;
  `enum class HouseTime { PAST, TODAY, COMING }`;
  `@Composable fun House(windows: Windows, time: HouseTime, description: String, modifier: Modifier = Modifier)`;
  `@Composable fun ClockHouse(minutes: String, done: Boolean, time: HouseTime, description: String, modifier: Modifier = Modifier)`;
  `@Composable fun LowHouse(icon: ImageVector, done: Boolean, time: HouseTime, description: String, modifier: Modifier = Modifier)`;
  `@Composable fun RestTree(description: String, modifier: Modifier = Modifier)`

- [x] **Step 1: Write the failing test**

```kotlin
@Test fun aWindowForEachKilometre() {
    fun w(planned: Double?, ran: Double, miles: Boolean = false) = windows(planned, ran, miles).let { Triple(it.count, it.lit, it.columns) }
    assertEquals(Triple(8, 0, 2), w(8_000.0, 0.0))
    assertEquals(Triple(8, 5, 2), w(8_000.0, 5_400.0))
    assertEquals(Triple(5, 5, 2), w(5_000.0, 4_980.0))      // a hair short is done
    assertEquals(Triple(7, 7, 2), w(5_000.0, 7_200.0))      // longer than planned
    assertEquals(Triple(6, 6, 2), w(null, 6_300.0))         // no plan: what was run
    assertEquals(Triple(1, 1, 2), w(null, 400.0))           // never a house without a window
    assertEquals(Triple(42, 0, 3), w(42_195.0, 0.0))
    assertEquals(Triple(26, 0, 3), w(42_195.0, 0.0, miles = true))
}
```

- [x] **Step 2: Run the module's tests.** Expected: FAIL, `windows` is unknown.
- [x] **Step 3: Write `windows`.** The unit is 1,000 m, or 1,609.344 m with `miles`. Planned is rounded to the nearest
  unit. Lit is what was run plus 5% of a unit, rounded down. The count is the larger of both, at least 1; without a plan
  at least one window is lit. Three columns above 20 windows, otherwise two.
- [x] **Step 4: Write the houses.** `TODAY` is orange with dark windows that turn `Lamp` when run; `PAST` and `COMING` are
  `#2E2842`, and `COMING` has no light in it. All houses of a week stand on one line, and a window is the same size in
  each, so that a longer run is a taller house. The windows go on one after another when their page comes up.
- [x] **Step 5: Run the tests.** Expected: PASS. **Step 6: Commit** `git commit -m "A distance as windows"`.

### Task 5: The stone

**Files:** Create `Stone.kt`

**Interfaces:**
- Consumes: `signType()`
- Produces: `@Composable fun Stone(number: String, unit: String, description: String, modifier: Modifier = Modifier, small: String? = null)`
  (`small`: a second line, such as a record's time)

- [x] **Step 1: Write it.** A stone with a round top, `#B0A9C2`, words in `Ink`. The number is on one line and gets smaller
  until it fits ("42.2" too). It has no rule of its own to test; Task 6 is where it is checked.
- [x] **Step 2: Build** `./gradlew :mobile:designsystem:testAndroidHostTest`. Expected: `BUILD SUCCESSFUL`.
- [x] **Step 3: Commit** `git commit -m "The kilometre stone"`.

### Task 6: Look at all of them on a phone

Changed while building: the page with every piece went into the throwaway test app, not into the app's debug build. The app
stays as it is, and nothing has to be kept out of releases.

- [x] **Step 1:** A page with every piece in every state, with names in Latin, Cyrillic, Greek and Arabic letters.
- [x] **Step 2:** Pictures on the phone at normal and double text size.
- [x] **Step 3:** Through the Review Focus. Found and fixed: with less movement on, a lamp going out still flickered for a few
  frames, and a new sign showed crooked for one. `StillTest` keeps it so.
- [x] **Step 4:** The tests of the touched modules once: 29 in `:mobile:designsystem`, 334 in `:mobile:shared`, all passed.

---

Left for the step that first needs it: lamps going on one by one while the app works (step 4), the moving road (step 5),
and a friend's floor with curtains (step 7).
