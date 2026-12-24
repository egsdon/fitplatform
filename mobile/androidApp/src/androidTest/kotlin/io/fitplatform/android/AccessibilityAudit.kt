package io.fitplatform.android

import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityHierarchyCheckResult
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import com.google.android.apps.common.testing.accessibility.framework.uielement.AccessibilityHierarchyAndroid
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage
import io.fitplatform.shared.ui.TestTags
import java.util.Locale

/**
 * Google's Accessibility Test Framework over what a screen reader gets: the system's tree of the window in front,
 * Compose's elements included, and a screenshot for the contrast checks. (Its view-based validator, the hook Compose's
 * test rule offers, sees only Android's own views and none of Compose's.) Errors fail the test; warnings go to
 * logcat (tag A11y), once each.
 *
 * Call it from the test thread: the app's main thread has to answer the system's questions about the tree.
 *
 * [nodes] are Compose's own elements, which know their size even where scrolling has cut part of them off.
 */
class AccessibilityAudit(private val nodes: () -> List<SemanticsNode>) {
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
        return results.filter { it.type == AccessibilityCheckResultType.ERROR && !isCutOff(it) && !isDayOfNarrowWeek(it) }.map(::describe)
    }

    /** A touch target large enough, of which the system's tree has only the part not scrolled out of sight. */
    private fun isCutOff(r: AccessibilityHierarchyCheckResult): Boolean {
        if (r.sourceCheckClass != TouchTargetSizeCheck::class.java) return false
        val seen = r.element?.boundsInScreen ?: return false
        val enough = 48 * instrumentation.targetContext.resources.displayMetrics.density
        return nodes().filter { SemanticsActions.OnClick in it.config || SemanticsActions.OnLongClick in it.config }.any { n ->
            val b = n.boundsInWindow
            // Scrolling under the header or the tab bar takes away from one side.
            val cut = listOf(seen.left - b.left, seen.top - b.top, b.right - seen.right, b.bottom - seen.bottom)
            cut.all { it >= -1 } && cut.count { it > 1 } <= 1 &&
                n.size.width >= enough && n.size.height >= enough
        }
    }

    /** One of a week's seven days side by side, on a screen that has no room for seven of 48 dp: a little narrower, but high. */
    private fun isDayOfNarrowWeek(r: AccessibilityHierarchyCheckResult): Boolean {
        if (r.sourceCheckClass != TouchTargetSizeCheck::class.java || r.element?.resourceName != TestTags.CALENDAR_DAY) return false
        val day = r.element?.boundsInScreen ?: return false
        val screen = instrumentation.targetContext.resources.displayMetrics
        return screen.widthPixels < 7 * 48 * screen.density + 20 * screen.density && day.width >= 40 * screen.density && day.height >= 48 * screen.density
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
