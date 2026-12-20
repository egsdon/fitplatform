package io.fitplatform.android

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityHierarchyCheckResult
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.uielement.AccessibilityHierarchyAndroid
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage
import java.util.Locale

/**
 * Google's Accessibility Test Framework over what a screen reader gets: the system's tree of the window in front,
 * Compose's elements included, and a screenshot for the contrast checks. (Its view-based validator, the hook Compose's
 * test rule offers, sees only Android's own views and none of Compose's.) Errors fail the test; warnings go to
 * logcat (tag A11y), once each.
 *
 * Call it from the test thread: the app's main thread has to answer the system's questions about the tree.
 */
class AccessibilityAudit {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    // Connecting UiAutomation turns accessibility on in the app's process, as a screen reader would.
    private val automation = instrumentation.uiAutomation
    private val checks = AccessibilityCheckPreset.getAccessibilityHierarchyChecksForPreset(AccessibilityCheckPreset.LATEST)
    private val warned = mutableSetOf<String>()

    /**
     * Checks the screen as it is now; [where] names it in the failure. The tree is read piece by piece, so one read
     * while the screen changes (an answer from the server) can miss a piece: an error counts if a second look has it too.
     */
    fun check(where: String) {
        if (errors(where).isEmpty()) return
        Thread.sleep(SECOND_LOOK_MS)
        val errors = errors(where)
        if (errors.isNotEmpty()) throw AssertionError("Accessibility errors on $where:\n" + errors.joinToString("\n") { "- $it" })
    }

    private fun errors(where: String): List<String> {
        val root = automation.rootInActiveWindow ?: return emptyList()
        val hierarchy = AccessibilityHierarchyAndroid.newBuilder(root, instrumentation.targetContext).build()
        val parameters = Parameters().apply { automation.takeScreenshot()?.let { putScreenCapture(BitmapImage(it)) } }
        val results = checks.flatMap { it.runCheckOnHierarchy(hierarchy, null, parameters) }

        results.filter { it.type == AccessibilityCheckResultType.WARNING }
            .map(::describe).filter(warned::add)
            .forEach { Log.w("A11y", "$where: $it") }
        return results.filter { it.type == AccessibilityCheckResultType.ERROR }.map(::describe)
    }

    private fun describe(r: AccessibilityHierarchyCheckResult): String {
        val e = r.element
        return "${r.getMessage(Locale.ENGLISH)} [${e?.className} at ${e?.boundsInScreen}, text \"${e?.text}\", " +
            "description \"${e?.contentDescription}\", id ${e?.resourceName}]"
    }

    private companion object {
        const val SECOND_LOOK_MS = 1_000L
    }
}
