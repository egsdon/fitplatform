package io.fitplatform.android

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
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
import androidx.compose.ui.test.performSemanticsAction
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
    private val audit = AccessibilityAudit {
        compose.onAllNodes(SemanticsMatcher("any element") { true }, useUnmergedTree = true).fetchSemanticsNodes()
    }

    @Test
    fun signInOpenTheRunAndItsMapSaveTheProfileSignOutAndDeleteAnAccount() {
        signIn()

        // Today knows who signed in once the profile has loaded: their initials lead to it.
        await(profileOf("Robin"), "the profile button on Today")
        // Today's plan, from the calendar: the test account has none and its run was two days ago, so nothing; or, when
        // this test ran before against the same server, the workout it added below.
        await(hasText("No plan yet") or hasText(WORKOUT, substring = true), "today's plan on Today")

        // Activities: the seeded run and its detail screen.
        compose.onNodeWithTag(TestTags.tab("Activities")).performClick()
        await(hasTestTag(TestTags.ACTIVITY_CARD), "the seeded run in the list")
        compose.onAllNodesWithTag(TestTags.ACTIVITY_CARD).onFirst().performClick()

        // Its button appears only once the map has its style and tiles from OpenFreeMap.
        await(hasTestTag(TestTags.MAP_EXPAND), "the map to load", MAP_TIMEOUT_MS)
        compose.onNodeWithTag(TestTags.MAP_EXPAND).performClick()
        await(hasTestTag(TestTags.MAP_CLOSE), "the full-screen map")
        compose.onNodeWithTag(TestTags.MAP_CLOSE).performClick()
        awaitGone(hasTestTag(TestTags.MAP_CLOSE), "the full-screen map to close")
        // The run as a picture to share: its preview and the button that sends it. Back closes it, sending nothing.
        compose.onNodeWithTag(TestTags.SHARE_RUN).performClick()
        await(hasTestTag(TestTags.SHARE_PICTURE), "the picture to share")
        compose.onNodeWithTag(TestTags.SHARE_PREVIEW).assertExists()
        Espresso.pressBack()
        awaitGone(hasTestTag(TestTags.SHARE_PICTURE), "the picture to close")
        scrollTo(TestTags.SPLITS)
        compose.onNodeWithTag(TestTags.BACK).performClick()

        // Plan: this week, fetched from the server.
        compose.onNodeWithTag(TestTags.tab("Plan")).performClick()
        await(hasTestTag(TestTags.CALENDAR_WEEK), "this week on Plan")

        // A workout of your own: started from a kind, named, then shown on its own page.
        compose.onNodeWithTag(TestTags.ADD_WORKOUT).performClick()
        await(hasTestTag(TestTags.workoutStart("EASY")), "the kinds of workout")
        compose.onNodeWithTag(TestTags.workoutStart("EASY")).performClick()
        await(hasTestTag(TestTags.RENAME_WORKOUT), "the workout editor")
        compose.onNodeWithTag(TestTags.RENAME_WORKOUT).performClick()
        await(hasTestTag(TestTags.WORKOUT_NAME), "the sheet with the workout's name")
        compose.onNodeWithTag(TestTags.WORKOUT_NAME).performTextReplacement(WORKOUT)
        // A keyboard closing (or restarting) mid-tap moves the button away from under it.
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.PICK_USE).performClick()
        awaitGone(hasTestTag(TestTags.WORKOUT_NAME), "the sheet to close")
        scrollTo(TestTags.SAVE_WORKOUT)
        compose.onNodeWithTag(TestTags.SAVE_WORKOUT).performClick()
        await(hasTestTag(TestTags.SCREEN_TITLE) and hasText(WORKOUT), "the new workout's page")
        scrollTo(TestTags.EDIT_WORKOUT)
        compose.onNodeWithTag(TestTags.BACK).performClick()
        awaitGone(hasTestTag(TestTags.EDIT_WORKOUT), "the workout's page to close")
        scrollTo(TestTags.MODE_MONTH)
        compose.onNodeWithTag(TestTags.MODE_MONTH).performClick()
        await(hasTestTag(TestTags.CALENDAR_MONTH), "this month on Plan")

        // Progress: weekly running from the server, this week picked to begin with.
        compose.onNodeWithTag(TestTags.tab("Progress")).performClick()
        await(hasTestTag(TestTags.OPEN_PROFILE), "Progress")
        scrollTo(TestTags.PROGRESS_RUNNING)
        await(hasContentDescription("This week, so far", substring = true), "this week on the running chart")

        // A race time Garmin predicts, copied from the watch: picked on the wheels, then on its row.
        scrollTo(TestTags.PROGRESS_PREDICTIONS)
        compose.onNodeWithTag(TestTags.prediction(5_000.0)).performScrollTo().performClick()
        await(hasTestTag(TestTags.PICK_USE), "the sheet with the predicted time")
        val time = picked()
        compose.onNodeWithTag(TestTags.PICK_USE).performClick()
        await(hasTestTag(TestTags.prediction(5_000.0)) and hasText(time), "the predicted time on its row")

        // Profile: another weight, picked on its wheel and saved at once.
        openProfile()
        scrollTo(TestTags.WEIGHT)
        compose.onNodeWithTag(TestTags.WEIGHT).performClick()
        await(weightWheel, "the weight wheel")
        val at = compose.onNode(weightWheel).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        compose.onNode(weightWheel).performSemanticsAction(SemanticsActions.SetProgress) { it(at + 1) }
        compose.waitForIdle()
        val weight = picked()
        compose.onNodeWithTag(TestTags.PICK_USE).performClick()
        await(hasTestTag(TestTags.WEIGHT) and hasText(weight, substring = true), "the weight on its row")
        waitUntilListHolds(TestTags.MESSAGE, "the save confirmation")
        await(hasTestTag(TestTags.MESSAGE) and hasText("Profile saved."), "the save confirmation")

        // Sign out, sign back in: the weight is still there.
        signOut()
        signIn()
        await(profileOf("Robin"), "Today after signing in again")
        openProfile()
        scrollTo(TestTags.WEIGHT)
        await(hasTestTag(TestTags.WEIGHT) and hasText(weight, substring = true), "the saved weight after signing in again")

        // Delete an account: a new one, so the seeded account is there for the next run.
        signOut()
        await(hasTestTag(TestTags.GO_REGISTER), "the sign-in screen")
        compose.onNodeWithTag(TestTags.GO_REGISTER).performScrollTo().performClick()
        await(hasTestTag(TestTags.REGISTER_EMAIL), "the register screen")
        val email = "smoke-${System.currentTimeMillis()}@fitplatform.test"
        compose.onNodeWithTag(TestTags.REGISTER_NAME).performTextInput("Deletable")
        compose.onNodeWithTag(TestTags.REGISTER_EMAIL).performTextInput(email)
        compose.onNodeWithTag(TestTags.REGISTER_PASSWORD).performTextInput(PASSWORD)
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.CREATE_ACCOUNT).performScrollTo().performClick()
        await(profileOf("Deletable"), "Today for the new account")
        openProfile()
        openAccount()
        // Export asks first: a stray tap starts nothing.
        compose.onNodeWithTag(TestTags.EXPORT_DATA).performClick()
        await(hasTestTag(TestTags.CONFIRM_EXPORT), "the export question")
        Espresso.pressBack()
        awaitGone(hasTestTag(TestTags.CONFIRM_EXPORT), "the export question to close")
        scrollTo(TestTags.DELETE_ACCOUNT)
        compose.onNodeWithTag(TestTags.DELETE_ACCOUNT).performClick()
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

    /** The round button with someone's initials, on Today and Progress; a screen reader hears whose profile it is. */
    private fun profileOf(name: String) = hasTestTag(TestTags.OPEN_PROFILE) and hasContentDescription(name, substring = true)

    /** What the button of a sheet with wheels would use. */
    private fun picked() = compose.onNodeWithTag(TestTags.PICK_USE).fetchSemanticsNode().config[SemanticsProperties.Text].first().text.removePrefix("Use ")

    private val weightWheel = hasContentDescription("Weight") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    private fun openProfile() {
        compose.onNodeWithTag(TestTags.OPEN_PROFILE).performClick()
        // The page is a list: its parts are there once it has the profile and is scrolled to them.
        waitUntilListHolds(TestTags.WEIGHT, "the profile")
        audit.check("the profile")
    }

    /** From the profile: exporting, signing out and deleting are on the Account page. */
    private fun openAccount() {
        scrollTo(TestTags.OPEN_ACCOUNT)
        compose.onNodeWithTag(TestTags.OPEN_ACCOUNT).performClick()
        await(hasTestTag(TestTags.SIGN_OUT), "the account page")
    }

    private fun signOut() {
        openAccount()
        scrollTo(TestTags.SIGN_OUT)
        compose.onNodeWithTag(TestTags.SIGN_OUT).performClick()
    }

    private fun waitUntilListHolds(tag: String, what: String) =
        waitFor(what, TIMEOUT_MS) { runCatching { scrollTo(tag) }.isSuccess }

    private fun signIn() {
        await(hasTestTag(TestTags.EMAIL), "the sign-in screen")
        compose.onNodeWithTag(TestTags.EMAIL).performTextInput(EMAIL)
        compose.onNodeWithTag(TestTags.PASSWORD).performTextInput(PASSWORD)
        // On a small screen the keyboard covers the button: close it first, as a user would.
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.SIGN_IN).performScrollTo().performClick()
    }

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

    /** Network calls are not something Compose waits for, so wait for what they lead to. */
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
        const val WORKOUT = "Smoke test run"
        const val TIMEOUT_MS = 15_000L
        const val MAP_TIMEOUT_MS = 60_000L
    }
}
