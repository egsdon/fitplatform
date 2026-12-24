package io.fitplatform.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until

// What the generator and the benchmark do in the app. Test tags are exposed as resource ids (AndroidApp.kt),
// which is how By.res finds them. The account is the UI test server's seeded one (backend/…/uitest), so the
// screens have data; it is test data, recreated on each start of that server.

internal const val PACKAGE = "io.fitplatform.app"
private const val TIMEOUT = 15_000L
private const val EMAIL = "robin@fitplatform.test"
private const val PASSWORD = "smoke-test-password"

internal fun MacrobenchmarkScope.signInIfNeeded() {
    val first = device.wait(Until.hasObject(By.res("first-sign-in")), 3_000)
    // The sign the app opens with is over the page: a tap would only end it.
    device.wait(Until.gone(By.res("opening")), 5_000)
    if (first) device.findObject(By.res("first-sign-in")).click()
    if (!device.wait(Until.hasObject(By.res("auth-email")), 5_000)) return
    device.findObject(By.res("auth-email")).text = EMAIL
    device.findObject(By.res("auth-password")).text = PASSWORD
    device.findObject(By.res("auth-sign-in")).click()
    check(device.wait(Until.hasObject(By.res("tab-Town")), TIMEOUT)) { "Not signed in: is the UI test server running?" }
}

/** Your runs, a run's page with its map and charts, and every tab. */
internal fun MacrobenchmarkScope.everyTab() {
    tab("You")
    device.wait(Until.hasObject(By.res("open-runs")), TIMEOUT)
    device.findObject(By.res("open-runs"))?.click()
    if (device.wait(Until.hasObject(By.res("activity-card")), TIMEOUT)) {
        device.findObject(By.res("activity-card")).click()
        device.wait(Until.gone(By.res("activity-card")), TIMEOUT)
        // The splits and the charts are below the map.
        flingDown()
        device.wait(Until.hasObject(By.res("detail-splits")), TIMEOUT / 3)
        // Along a chart, as far as one shows: its marker and the map's follow the finger.
        device.findObject(By.descContains(" chart, from"))?.swipe(Direction.RIGHT, 0.6f)
        flingDown()
        device.pressBack()
        device.wait(Until.hasObject(By.res("activity-card")), TIMEOUT)
    }
    flingDown()
    device.pressBack()

    for (name in listOf("Plan", "Feed", "You", "Town")) {
        tab(name)
        device.waitForIdle()
        flingDown()
    }
}

/** The pages behind the tabs with hills of their own: a workout, a new one, the settings, a journey, the trophies, the town,
 * the gym, the year and its film, a race. */
internal fun MacrobenchmarkScope.pagesBehind() {
    tab("Plan")
    visit("workout-card", "edit-workout")
    device.findObject(By.res("add-workout"))?.click()
    if (visit("start-intervals", "save-workout")) device.pressBack()
    // Down each of these pages: the map behind Town, the friends and ranks behind Feed, the road to a city and the trophies behind You.
    tab("Town")
    if (device.wait(Until.hasObject(By.res("town-picture")), TIMEOUT / 3)) {
        device.findObject(By.res("town-picture")).click()
        device.waitForIdle()
        flingDown()
        visit("open-streets", "streets-map")
        device.pressBack()
    }
    tab("Feed")
    flingDown()
    device.findObject(By.res("open-people"))?.click()
    visit("open-rank", "rank-next")
    device.pressBack()
    tab("You")
    visit("open-settings", "living-sky")
    flingDown()
    visit("open-body", "progress-running")
    visit("open-journey", "journey-top")
    visit("open-trophies", "trophies-count")
    // The year, and its film: drawn a frame at a time, so its code should be ready.
    if (device.wait(Until.hasObject(By.res("open-year")), TIMEOUT / 3)) {
        device.findObject(By.res("open-year")).click()
        if (device.wait(Until.hasObject(By.res("year-film")), TIMEOUT / 3)) {
            device.findObject(By.res("year-film")).click()
            device.wait(Until.hasObject(By.res("film")), TIMEOUT / 3)
            Thread.sleep(3_000)
            device.pressBack()
        }
        device.pressBack()
        device.waitForIdle()
    }
    tab("Plan")
    visit("home-race", "race-top")
}

/** Opens the page behind [button], waits for [shows] on it, goes down it and comes back. False when there is no such button. */
private fun MacrobenchmarkScope.visit(button: String, shows: String): Boolean {
    if (!device.wait(Until.hasObject(By.res(button)), TIMEOUT / 3)) return false
    device.findObject(By.res(button)).click()
    device.wait(Until.hasObject(By.res(shows)), TIMEOUT / 3)
    flingDown()
    device.pressBack()
    device.waitForIdle()
    return true
}

/** Down the page. A list that redraws itself as its data arrives is another one by the time it is flung: found again. */
private fun MacrobenchmarkScope.flingDown() {
    repeat(3) {
        try {
            device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
            return
        } catch (_: StaleObjectException) {
            device.waitForIdle()
        }
    }
}

private fun MacrobenchmarkScope.tab(name: String) {
    if (!device.wait(Until.hasObject(By.res("tab-$name")), TIMEOUT / 3)) {
        // A Back too many leaves the app: in again.
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.res("tab-$name")), TIMEOUT)) { "No $name tab" }
    }
    device.findObject(By.res("tab-$name")).click()
}
