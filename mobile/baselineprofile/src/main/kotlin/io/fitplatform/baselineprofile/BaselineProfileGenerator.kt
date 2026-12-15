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

    /** The screens a new user opens first. */
    @Test
    fun everyScreen() = rule.collect(packageName = PACKAGE) {
        pressHome()
        startActivityAndWait()
        signInIfNeeded()
        everyScreen()
    }
}
