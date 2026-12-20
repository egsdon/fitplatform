package io.fitplatform.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

// What the generator and the benchmark do in the app. Test tags are exposed as resource ids (AndroidApp.kt),
// which is how By.res finds them. The account is the UI test server's seeded one (backend/…/uitest), so the
// screens have data; it is test data, recreated on each start of that server.

internal const val PACKAGE = "io.fitplatform.app"
private const val TIMEOUT = 15_000L
private const val EMAIL = "robin@fitplatform.test"
private const val PASSWORD = "smoke-test-password"

internal fun MacrobenchmarkScope.signInIfNeeded() {
    if (!device.wait(Until.hasObject(By.res("auth-email")), 5_000)) return
    device.findObject(By.res("auth-email")).text = EMAIL
    device.findObject(By.res("auth-password")).text = PASSWORD
    device.findObject(By.res("auth-sign-in")).click()
    check(device.wait(Until.hasObject(By.res("tab-Today")), TIMEOUT)) { "Not signed in: is the UI test server running?" }
}

/** The activity list, a run's page with its charts and map, then every other tab and the profile. */
internal fun MacrobenchmarkScope.everyScreen() {
    tab("Activities")
    if (device.wait(Until.hasObject(By.res("activity-card")), TIMEOUT)) {
        device.findObject(By.res("activity-card")).click()
        device.wait(Until.hasObject(By.res("detail-splits")), TIMEOUT)
        device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
        device.pressBack()
        device.wait(Until.hasObject(By.res("activity-card")), TIMEOUT)
    }
    device.findObject(By.scrollable(true))?.fling(Direction.DOWN)

    for (name in listOf("Plan", "Progress", "Today")) {
        tab(name)
        device.waitForIdle()
        device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
    }
    device.findObject(By.res("open-profile"))?.click()
    device.waitForIdle()
    device.findObject(By.scrollable(true))?.fling(Direction.DOWN)
    device.pressBack()
}

private fun MacrobenchmarkScope.tab(name: String) {
    check(device.wait(Until.hasObject(By.res("tab-$name")), TIMEOUT)) { "No $name tab" }
    device.findObject(By.res("tab-$name")).click()
}
