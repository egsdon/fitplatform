package io.fitplatform.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold start to the first frame, as on a fresh install without and with the baseline profile. Run on a phone for real
 * numbers (on an emulator the difference was within noise), with the UI test server running:
 *   ./gradlew :mobile:baselineprofile:connectedBenchmarkReleaseAndroidTest
 * On a phone, first `adb reverse tcp:8080 tcp:8080` and add -Pfitplatform.apiBaseUrl=http://localhost:8080/ ;
 * on an emulator add -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR.
 */
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun withoutProfile() = coldStart(CompilationMode.None())

    @Test
    fun withBaselineProfile() = coldStart(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun coldStart(mode: CompilationMode) {
        var signedIn = false
        rule.measureRepeated(
            packageName = PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = mode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = {
                if (!signedIn) {
                    startActivityAndWait()
                    signInIfNeeded()
                    signedIn = true
                    killProcess()
                }
                pressHome()
            },
        ) {
            startActivityAndWait()
        }
    }
}
