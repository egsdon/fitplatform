package io.fitplatform.android

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToLog
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.fitplatform.shared.ui.TestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end smoke test of the real app against a real backend: the UI test server
 * (`./gradlew :backend:uiTestServer`, see backend/.../uitest/UiTestServer.kt), reached from the
 * emulator at 10.0.2.2:8080. The iOS app runs the same steps in mobile/iosApp/iosAppUITests.
 *
 * The test orchestrator clears the app's data first, so it always starts signed out.
 *
 * CI's emulator has a small screen (320 x 640), so the test scrolls to what it taps, as a user would.
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    /** Each screen the test waits for is checked for accessibility too: see [AccessibilityAudit]. */
    private val audit = AccessibilityAudit()

    @Test
    fun signInOpenTheRunAndItsMapSaveTheProfileSignOutAndDeleteAnAccount() {
        signIn()

        // Home greets the account holder once the profile has loaded.
        await(hasTestTag(TestTags.SCREEN_TITLE) and hasText("Robin", substring = true), "the greeting on Home")
        // Today, from the calendar: the test account has no plan and its run was two days ago, so nothing; or, when
        // this test ran before against the same server, the workout it added below.
        await(hasText("No plan yet") or hasText("Smoke test run", substring = true), "today on Home")

        // Activities: the seeded run and its detail screen.
        compose.onNodeWithTag(TestTags.tab("Activities")).performClick()
        await(hasTestTag(TestTags.ACTIVITY_CARD), "the seeded run in the list")
        compose.onAllNodesWithTag(TestTags.ACTIVITY_CARD).onFirst().performClick()

        // The map loads once its card is on screen. Its button appears only once the map has its
        // style and tiles from OpenFreeMap.
        scrollTo(TestTags.ROUTE_MAP)
        await(hasTestTag(TestTags.MAP_EXPAND), "the map to load", MAP_TIMEOUT_MS)
        compose.onNodeWithTag(TestTags.MAP_EXPAND).performScrollTo().performClick()
        await(hasTestTag(TestTags.MAP_CLOSE), "the full-screen map")
        compose.onNodeWithTag(TestTags.MAP_CLOSE).performClick()
        awaitGone(hasTestTag(TestTags.MAP_CLOSE), "the full-screen map to close")
        scrollTo(TestTags.SPLITS)
        compose.onNodeWithTag(TestTags.BACK).performClick()

        // Calendar: this week, fetched from the server.
        compose.onNodeWithTag(TestTags.tab("Calendar")).performClick()
        await(hasTestTag(TestTags.CALENDAR_WEEK), "this week on the calendar")

        // A workout of your own: added from the week through the editor, then shown on its own page.
        scrollTo(TestTags.ADD_WORKOUT)
        compose.onNodeWithTag(TestTags.ADD_WORKOUT).performClick()
        await(hasTestTag(TestTags.WORKOUT_NAME), "the workout editor")
        compose.onNodeWithTag(TestTags.WORKOUT_NAME).performTextInput("Smoke test run")
        // A keyboard closing (or restarting) mid-tap moves the button away from under it.
        Espresso.closeSoftKeyboard()
        scrollTo(TestTags.SAVE_WORKOUT)
        compose.onNodeWithTag(TestTags.SAVE_WORKOUT).performClick()
        await(hasTestTag(TestTags.EDIT_WORKOUT), "the new workout's page")
        compose.onNodeWithTag(TestTags.BACK).performClick()
        // The calendar keeps its place near the bottom, where the week's card may not be laid out: wait for the page to go.
        awaitGone(hasTestTag(TestTags.EDIT_WORKOUT), "the workout's page to close")
        // Back up to the switch.
        scrollTo(TestTags.MODE_MONTH)
        compose.onNodeWithTag(TestTags.MODE_MONTH).performClick()
        await(hasTestTag(TestTags.CALENDAR_MONTH), "this month on the calendar")

        // Coach: what it knows about you, from the server.
        compose.onNodeWithTag(TestTags.tab("Coach")).performClick()
        await(hasTestTag(TestTags.COACH_SNAPSHOT), "what the coach knows")
        // A review now: the test server's coach answers with a note.
        await(hasTestTag(TestTags.COACH_REVIEW), "the review button")
        compose.onNodeWithTag(TestTags.COACH_REVIEW).performClick()
        await(hasText("Your week looks on track", substring = true), "the coach's note")

        // Progress: weekly running from the server, this week picked to begin with.
        compose.onNodeWithTag(TestTags.tab("Progress")).performClick()
        await(hasText("This week, so far", substring = true), "this week on the running chart")

        // Profile: save a weight. One that differs from the stored one, so there is a change to save
        // even when the test runs again against the same server.
        compose.onNodeWithTag(TestTags.tab("Profile")).performClick()
        await(hasTestTag(TestTags.WEIGHT), "the profile form")
        val stored = compose.onNodeWithTag(TestTags.WEIGHT).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        val weight = if (stored == "70") "71" else "70"
        compose.onNodeWithTag(TestTags.WEIGHT).performScrollTo().performTextReplacement(weight)
        // The keyboard resizes the screen as it goes: close it, as a user would, so the button stays put.
        Espresso.closeSoftKeyboard()
        await(hasTestTag(TestTags.SAVE_PROFILE), "the Save button for the change")
        compose.onNodeWithTag(TestTags.SAVE_PROFILE).performScrollTo().performClick()
        await(hasTestTag(TestTags.MESSAGE) and hasText("Profile saved."), "the save confirmation")

        // Sign out, sign back in: the weight is still there.
        compose.onNodeWithTag(TestTags.SIGN_OUT).performScrollTo().performClick()
        signIn()
        await(hasTestTag(TestTags.SCREEN_TITLE) and hasText("Robin", substring = true), "Home after signing in again")
        compose.onNodeWithTag(TestTags.tab("Profile")).performClick()
        await(hasTestTag(TestTags.WEIGHT) and hasText(weight), "the saved weight after signing in again")

        // Delete an account: a new one, so the seeded account is there for the next run.
        compose.onNodeWithTag(TestTags.SIGN_OUT).performScrollTo().performClick()
        await(hasTestTag(TestTags.GO_REGISTER), "the sign-in screen")
        compose.onNodeWithTag(TestTags.GO_REGISTER).performScrollTo().performClick()
        await(hasTestTag(TestTags.REGISTER_EMAIL), "the register screen")
        val email = "smoke-${System.currentTimeMillis()}@fitplatform.test"
        compose.onNodeWithTag(TestTags.REGISTER_NAME).performTextInput("Deletable")
        compose.onNodeWithTag(TestTags.REGISTER_EMAIL).performTextInput(email)
        compose.onNodeWithTag(TestTags.REGISTER_PASSWORD).performTextInput(PASSWORD)
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.CREATE_ACCOUNT).performScrollTo().performClick()
        await(hasTestTag(TestTags.SCREEN_TITLE) and hasText("Deletable", substring = true), "Home for the new account")
        compose.onNodeWithTag(TestTags.tab("Profile")).performClick()
        await(hasTestTag(TestTags.DELETE_ACCOUNT), "the delete button")
        compose.onNodeWithTag(TestTags.DELETE_ACCOUNT).performScrollTo().performClick()
        await(hasTestTag(TestTags.DELETE_PASSWORD), "the delete dialog")
        compose.onNodeWithTag(TestTags.DELETE_PASSWORD).performTextInput(PASSWORD)
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.CONFIRM_DELETE).performClick()
        await(hasTestTag(TestTags.EMAIL), "the sign-in screen after deleting")
        // It is gone: signing in with it fails. Sent with the keyboard's action key this time, as people do.
        compose.onNodeWithTag(TestTags.EMAIL).performTextInput(email)
        compose.onNodeWithTag(TestTags.PASSWORD).performTextInput(PASSWORD)
        compose.onNodeWithTag(TestTags.PASSWORD).performImeAction()
        await(hasTestTag(TestTags.MESSAGE) and hasText("Invalid email or password"), "the sign-in error")
    }

    private fun signIn() {
        await(hasTestTag(TestTags.EMAIL), "the sign-in screen")
        compose.onNodeWithTag(TestTags.EMAIL).performTextInput(EMAIL)
        compose.onNodeWithTag(TestTags.PASSWORD).performTextInput(PASSWORD)
        // On a small screen the keyboard covers the button: close it first, as a user would.
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.SIGN_IN).performScrollTo().performClick()
    }

    /** Network calls are not something Compose waits for, so wait for what they lead to. */
    /** Scrolls until [tag] shows, in whichever list holds it: on a tablet a run's page sits beside the activities list. */
    private fun scrollTo(tag: String) {
        val lists = compose.onAllNodes(hasScrollToNodeAction())
        val count = lists.fetchSemanticsNodes().size
        var last: AssertionError? = null
        for (i in 0 until count) {
            try {
                lists[i].performScrollToNode(hasTestTag(tag))
                return
            } catch (e: AssertionError) {
                last = e
            }
        }
        throw AssertionError("No list on screen holds $tag", last)
    }

    private fun await(matcher: SemanticsMatcher, what: String, timeoutMs: Long = TIMEOUT_MS) {
        waitFor(what, timeoutMs) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        audit.check(what)
    }

    private fun awaitGone(matcher: SemanticsMatcher, what: String) =
        waitFor(what, TIMEOUT_MS) { compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }

    private fun waitFor(what: String, timeoutMs: Long, condition: () -> Boolean) {
        try {
            compose.waitUntil(timeoutMs, condition)
        } catch (e: ComposeTimeoutException) {
            compose.onRoot(useUnmergedTree = true).printToLog("SmokeTest")
            throw AssertionError("Waited ${timeoutMs / 1000} s for $what", e)
        }
    }

    private companion object {
        // The account UiTestServer creates (test data only).
        const val EMAIL = "robin@fitplatform.test"
        const val PASSWORD = "smoke-test-password"
        const val TIMEOUT_MS = 15_000L
        const val MAP_TIMEOUT_MS = 60_000L
    }
}
