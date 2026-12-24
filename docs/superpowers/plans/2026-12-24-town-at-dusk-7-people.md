# Town at dusk 7: People Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** People is one house: a floor for each friend, most points on top, seven windows for the days they ran this week.

**Architecture:** `PeopleHouse.kt` turns `FriendsDto` into floors, without any drawing; `PeopleHouseTop.kt` draws them.
`FriendsScreen` keeps its sheets, the rival and the invite. The server already sends the days (`FriendDto.days`).

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform.

**Spec:** [Town at dusk](../specs/2026-12-24-town-at-dusk-design.md), "People"

## Global Constraints

- Short, plain text, one short sentence at most, nothing said twice, in en, sq and de.
- Never a number the app doesn't have; who doesn't share runs has curtains, without a word against them.
- Drawing stays cheap. Every floor can be found with a finger and a screen reader.

## Review Focus

- Without friends: your floor and two to let, no empty page.
- Two with the same points: neither stands "second" to the other.
- An older server that sends no days: curtains, not dark windows.
- Text at twice its size and long names: name, windows and points still fit a floor.
- More than five: you are always in the picture, and everyone is one tap away.

### Task 1: Who lives where

**Files:** Create `shared/friends/PeopleHouse.kt`; Test `PeopleHouseTest.kt`

**Interfaces:** Produces `sealed interface Floor { Someone(id, name, points, days: Set<Int>?, slot: Int?); ToLet }`,
`PeopleHouse(floors: List<Floor>, more: Int)`, `peopleHouse(friends: FriendsDto, all: Boolean): PeopleHouse`,
`houseTitle(friends: FriendsDto): UiText`

- [x] The tests of `PeopleHouseTest` fail, then pass

### Task 2: The page

**Files:** Create `shared/friends/PeopleHouseTop.kt`; Modify `FriendsScreen.kt`, `FriendGames.kt` (`LiveCard`), texts;
Delete `shared/home/Climb.kt`, `ClimbTest.kt`

- [x] The house on top, the next rank's sign on its roof; a tap on a floor opens that friend, on "To let" the invite
- [x] Below: who is out running with "Shout", the rival, Crew and Latest runs, then the rest
- [x] The hill goes; tests of the module, the walk-through's tags kept
- [x] Looked at once: with friends, without, twice the text size
- [x] Commit
