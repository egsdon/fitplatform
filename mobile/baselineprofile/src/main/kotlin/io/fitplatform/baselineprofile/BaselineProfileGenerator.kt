package io.fitplatform.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Collects the baseline profile: the code a fresh install compiles ahead of time. [startup] also makes the startup
 * profile, which puts the classes needed for the first screen first in the app's code, so it is kept to just that.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** A start up to Home, signed in, as most starts are. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        signInIfNeeded()
    }

    /** The screens a new user opens first. A round takes about a minute, and later rounds only add stragglers: six at most. */
    @Test
    fun everyTab() = rule.collect(packageName = PACKAGE, maxIterations = 6) {
        pressHome()
        startActivityAndWait()
        signInIfNeeded()
        everyTab()
    }

    @Test
    fun pagesBehind() = rule.collect(packageName = PACKAGE, maxIterations = 6) {
        pressHome()
        startActivityAndWait()
        signInIfNeeded()
        makePlan()
        pagesBehind()
    }
}
