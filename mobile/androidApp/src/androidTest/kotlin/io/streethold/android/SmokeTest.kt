package io.streethold.android

import android.Manifest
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
import androidx.test.platform.app.InstrumentationRegistry
import io.streethold.shared.ui.TestTags
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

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
        // A new phone opens with a plan's first page; one that ran this before, with the sign-in.
        await(hasTestTag(TestTags.FIRST_SIGN_IN) or hasTestTag(TestTags.EMAIL), "the first page")
        // The sign the app opens with is over the page: a tap would only end it.
        awaitGone(hasTestTag(TestTags.OPENING), "the opening")
        if (compose.onAllNodesWithTag(TestTags.FIRST_SIGN_IN).fetchSemanticsNodes().isNotEmpty()) {
            nothingScrolls("the first page")
            compose.onNodeWithTag(TestTags.FIRST_SIGN_IN).performClick()
        }
        await(hasTestTag(TestTags.EMAIL), "the sign-in screen")
        nothingScrolls("the sign-in screen")
        signIn()

        // Asked once on each phone. Allowed beforehand, so the phone's own questions don't show.
        await(hasTestTag(TestTags.ALLOW_GO), "the page about what the phone asks")
        audit.check("what the phone asks")
        with(InstrumentationRegistry.getInstrumentation()) {
            for (what in listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)) {
                uiAutomation.grantRuntimePermission(targetContext.packageName, what)
            }
        }
        scrollTo(TestTags.ALLOW_GO)
        compose.onNodeWithTag(TestTags.ALLOW_GO).performClick()

        // The app opens on its first tab: no plan yet, so it is Home, with the way to start one.
        await(hasTestTag(TestTags.planGoal("FIVE_K")), "the start of a plan on Home")
        audit.check("the start of a plan")

        // What others did, behind the bell.
        compose.onNodeWithTag(TestTags.NOTICES).performClick()
        await(hasTestTag(TestTags.BACK), "the notifications")
        compose.waitForIdle()
        audit.check("the notifications")
        compose.onNodeWithTag(TestTags.BACK).performClick()
        await(hasTestTag(TestTags.NOTICES), "the bell again")

        // Town: no plan yet, so today's card offers one.
        compose.onNodeWithTag(TestTags.tab("Town")).performClick()
        // Scrolled to and seen in one go: cards that arrive above it push it off the screen again.
        waitFor("today on Town", TIMEOUT_MS) { runCatching { scrollTo(TestTags.HOME_TODAY) }.isSuccess }
        compose.waitForIdle()
        audit.check("today on Town")

        // A run starts from every tab, whatever today holds. Nothing is recorded here.
        for (tab in listOf("Plan", "Feed", "Town", "You")) {
            compose.onNodeWithTag(TestTags.tab(tab)).performClick()
            compose.onNodeWithTag(TestTags.RECORD).performClick()
            await(hasTestTag(TestTags.RECORD_OPTIONS), "the page a run starts on, from $tab")
            Espresso.pressBack()
            await(hasTestTag(TestTags.tab(tab)), "$tab again")
        }

        // Feed: your own run, and the way to your friends.
        compose.onNodeWithTag(TestTags.tab("Feed")).performClick()
        await(hasTestTag(TestTags.ACTIVITY_CARD), "the seeded run in the feed")
        audit.check("the feed")
        compose.onNodeWithTag(TestTags.OPEN_PEOPLE).performClick()
        waitUntilListHolds(TestTags.OPEN_BOARD, "your friends' page")
        compose.onNodeWithTag(TestTags.BACK).performClick()
        await(hasTestTag(TestTags.tab("Feed")), "the feed again")

        // Your runs, from You: the seeded run and its detail screen.
        compose.onNodeWithTag(TestTags.tab("You")).performClick()
        waitUntilListHolds(TestTags.OPEN_RUNS, "the way to your runs on You")
        compose.onNodeWithTag(TestTags.OPEN_RUNS).performClick()
        await(hasTestTag(TestTags.ACTIVITY_CARD), "the seeded run in the list")
        compose.onAllNodesWithTag(TestTags.ACTIVITY_CARD).onFirst().performClick()

        // Its button appears only once the map has its style and tiles.
        await(hasTestTag(TestTags.MAP_EXPAND), "the map to load", MAP_TIMEOUT_MS)
        // On a small phone the map's button is below the screen.
        compose.onNodeWithTag(TestTags.MAP_EXPAND).performScrollTo().performClick()
        await(hasTestTag(TestTags.MAP_CLOSE), "the full-screen map")
        compose.onNodeWithTag(TestTags.MAP_CLOSE).performClick()
        awaitGone(hasTestTag(TestTags.MAP_CLOSE), "the full-screen map to close")
        // The run as a picture to share: its preview and the button that sends it. Back closes it, sending nothing.
        compose.onNodeWithTag(TestTags.SHARE_RUN).performClick()
        await(hasTestTag(TestTags.SHARE_PICTURE), "the picture to share")
        compose.onNodeWithTag(TestTags.SHARE_PREVIEW).assertExists()
        compose.onNodeWithTag(TestTags.SHARE_AS_FILM).performClick()
        await(hasTestTag(TestTags.FILM), "the run as a video")
        Espresso.pressBack()
        awaitGone(hasTestTag(TestTags.SHARE_PICTURE), "the picture to close")
        scrollTo(TestTags.SPLITS)
        compose.onNodeWithTag(TestTags.BACK).performClick()
        await(hasTestTag(TestTags.ACTIVITY_CARD), "your runs again")
        compose.onNodeWithTag(TestTags.BACK).performClick()
        await(hasTestTag(TestTags.tab("Plan")), "the tabs again")

        // Plan: no plan yet, so the page for starting one.
        compose.onNodeWithTag(TestTags.tab("Plan")).performClick()
        await(hasTestTag(TestTags.planGoal("FIVE_K")), "the start of a plan on Plan")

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

        // A plan for VO2max: what it is for is picked on Plan, the other answers are filled in already.
        scrollTo(TestTags.planGoal("VO2MAX"))
        compose.onNodeWithTag(TestTags.planGoal("VO2MAX")).performClick()
        scrollTo(TestTags.NEW_PLAN)
        compose.onNodeWithTag(TestTags.NEW_PLAN).performClick()
        repeat(6) { i ->
            await(hasContentDescription("Step ${i + 2} of 8"), "question ${i + 2} of a new plan")
            compose.waitForIdle()
            audit.check("question ${i + 2} of a new plan")
            scrollTo(TestTags.PLAN_NEXT)
            compose.onNodeWithTag(TestTags.PLAN_NEXT).performClick()
        }
        await(hasContentDescription("Step 8 of 8"), "all the answers of a new plan")
        // An answer leads back to its question, and on from there to the answers again.
        scrollTo(TestTags.planAnswer("WEEK"))
        compose.onNodeWithTag(TestTags.planAnswer("WEEK")).performClick()
        await(hasContentDescription("Step 4 of 8"), "your week again")
        scrollTo(TestTags.PLAN_NEXT)
        compose.onNodeWithTag(TestTags.PLAN_NEXT).performClick()
        await(hasContentDescription("Step 8 of 8"), "all the answers again")
        scrollTo(TestTags.CREATE_DRAFT)
        compose.onNodeWithTag(TestTags.CREATE_DRAFT).performClick()
        awaitGone(hasTestTag(TestTags.CREATE_DRAFT), "the draft")
        waitFor("the button that approves the plan", TIMEOUT_MS) { runCatching { scrollTo(TestTags.APPROVE_PLAN) }.isSuccess }
        compose.onNodeWithTag(TestTags.APPROVE_PLAN).performClick()
        await(hasTestTag(TestTags.PLAN_BUILT), "the plan built and on the calendar")
        compose.onNodeWithTag(TestTags.PLAN_BUILT).performClick()
        awaitGone(hasTestTag(TestTags.PLAN_BUILT), "the plan's own page again")
        compose.onNodeWithTag(TestTags.BACK).performClick()
        await(hasTestTag(TestTags.CALENDAR_WEEK), "this week on Plan")
        scrollTo(TestTags.MODE_MONTH)
        compose.onNodeWithTag(TestTags.MODE_MONTH).performClick()
        // It opens at its top, not as far down as the week had been read.
        await(hasTestTag(TestTags.MODE_WEEK), "the way back to the week")
        val back = compose.onNodeWithTag(TestTags.MODE_WEEK).fetchSemanticsNode()
        assertEquals("What shows of the way back to the week", back.size.height, back.boundsInRoot.height.roundToInt())
        await(hasTestTag(TestTags.CALENDAR_MONTH), "this month on Plan")

        // Body, from You: weekly running from the server, this week picked to begin with.
        compose.onNodeWithTag(TestTags.tab("You")).performClick()
        waitUntilListHolds(TestTags.OPEN_BODY, "the way to Body on You")
        audit.check("the year on You")
        compose.onNodeWithTag(TestTags.OPEN_BODY).performClick()
        waitUntilListHolds(TestTags.PROGRESS_RUNNING, "the running chart on Body")
        await(hasContentDescription("This week, so far", substring = true), "this week on the running chart")
        compose.onNodeWithTag(TestTags.BACK).performClick()

        // Profile: another weight, picked on its wheel, then saved.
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
        compose.onNodeWithTag(TestTags.SAVE_PROFILE).performClick()
        await(hasTestTag(TestTags.MESSAGE) and hasText("Profile saved."), "the save confirmation")

        // Sign out, sign back in: the weight is still there.
        signOut()
        signIn()
        await(hasTestTag(TestTags.tab("Plan")), "Plan after signing in again")
        openProfile()
        scrollTo(TestTags.WEIGHT)
        await(hasTestTag(TestTags.WEIGHT) and hasText(weight, substring = true), "the saved weight after signing in again")

        // Delete an account: a new one, so the seeded account is there for the next run.
        signOut()
        await(hasTestTag(TestTags.GO_REGISTER), "the sign-in screen")
        compose.onNodeWithTag(TestTags.GO_REGISTER).performScrollTo().performClick()
        await(hasTestTag(TestTags.REGISTER_NAME), "the register screen")
        nothingScrolls("the register screen")
        val email = "smoke-${System.currentTimeMillis()}@streethold.test"
        val username = "smoke${System.currentTimeMillis()}"
        compose.onNodeWithTag(TestTags.REGISTER_NAME).performTextInput("Deletable")
        compose.onNodeWithTag(TestTags.REGISTER_USERNAME).performTextReplacement(username)
        // On a small screen the keyboard is over the button.
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.REGISTER_NEXT).performClick()
        await(hasTestTag(TestTags.REGISTER_EMAIL), "the second page of signing up")
        // Its keyboard opens by itself. With it the page is whole too, except on a screen as small as CI's.
        if (compose.activity.resources.configuration.screenHeightDp < SMALL_DP) {
            waitFor("the second page of signing up to be whole", TIMEOUT_MS) { Espresso.closeSoftKeyboard(); runCatching { nothingScrolls("it") }.isSuccess }
        }
        nothingScrolls("the second page of signing up")
        compose.onNodeWithTag(TestTags.REGISTER_EMAIL).performTextInput(email)
        compose.onNodeWithTag(TestTags.REGISTER_PASSWORD).performTextInput(PASSWORD)
        compose.onNodeWithTag(TestTags.REGISTER_REPEAT).performTextInput(PASSWORD)
        Espresso.closeSoftKeyboard()
        compose.onNodeWithTag(TestTags.CREATE_ACCOUNT).performScrollTo().performClick()
        agree()
        // What it is here for: to compete, which leads to its friends.
        await(hasTestTag(TestTags.welcome("COMPETE")), "the welcome page") // its button can be further down
        compose.onNodeWithTag(TestTags.welcome("COMPETE")).performScrollTo().performClick()
        scrollTo(TestTags.WELCOME_GO)
        compose.onNodeWithTag(TestTags.WELCOME_GO).performClick()
        waitFor("People after the welcome page", TIMEOUT_MS) { runCatching { scrollTo(TestTags.FRIENDS_INVITE) }.isSuccess }
        compose.onNodeWithTag(TestTags.BACK).performClick()
        waitUntilListHolds(TestTags.planGoal("FIVE_K"), "Plan for the new account")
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
        // It is gone: signing in with it fails. By its username, sent with the keyboard's action key this time, as people do.
        compose.onNodeWithTag(TestTags.EMAIL).performTextInput(username)
        compose.onNodeWithTag(TestTags.PASSWORD).performTextInput(PASSWORD)
        compose.onNodeWithTag(TestTags.PASSWORD).performImeAction()
        await(hasTestTag(TestTags.MESSAGE) and hasText("Wrong username, email or password"), "the sign-in error")
    }

    /** What the button of a sheet with wheels would use. */
    private fun picked() = compose.onNodeWithTag(TestTags.PICK_USE).fetchSemanticsNode().config[SemanticsProperties.Text].first().text.removePrefix("Use ")

    private val weightWheel = hasContentDescription("Weight") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    private fun openProfile() {
        compose.onNodeWithTag(TestTags.tab("You")).performClick()
        await(hasTestTag(TestTags.HOME_PROFILE), "your picture on You")
        compose.onNodeWithTag(TestTags.HOME_PROFILE).performClick()
        // The page is a list: its parts are there once it has the profile and is scrolled to them.
        waitUntilListHolds(TestTags.WEIGHT, "the profile")
        audit.check("the profile")
    }

    /** From the profile to the settings: exporting and deleting are on the account page. */
    private fun openAccount() {
        compose.onNodeWithTag(TestTags.OPEN_SETTINGS).performClick()
        await(hasTestTag(TestTags.OPEN_ACCOUNT), "the settings")
        audit.check("the settings")
        scrollTo(TestTags.OPEN_ACCOUNT)
        compose.onNodeWithTag(TestTags.OPEN_ACCOUNT).performClick()
        waitUntilListHolds(TestTags.EXPORT_DATA, "the account page")
    }

    private fun signOut() {
        compose.onNodeWithTag(TestTags.OPEN_SETTINGS).performClick()
        waitUntilListHolds(TestTags.SIGN_OUT, "the settings")
        scrollTo(TestTags.SIGN_OUT)
        compose.onNodeWithTag(TestTags.SIGN_OUT).performClick()
    }

    private fun waitUntilListHolds(tag: String, what: String) =
        waitFor(what, TIMEOUT_MS) { runCatching { scrollTo(tag) }.isSuccess }

    /** A new account says yes to the terms, and to the use of health data. */
    private fun agree() {
        await(hasTestTag(TestTags.AGREE_TERMS), "the terms")
        compose.onNodeWithTag(TestTags.AGREE_TERMS).performScrollTo().performClick()
        compose.onNodeWithTag(TestTags.AGREE_HEALTH).performScrollTo().performClick()
        scrollTo(TestTags.AGREE_GO)
        compose.onNodeWithTag(TestTags.AGREE_GO).performClick()
    }

    /** Signing in and up are whole on the screen. */
    private fun nothingScrolls(what: String) =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes().forEach {
            assertEquals("$what scrolls", 0f, it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue(), 0f)
        }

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
        const val SMALL_DP = 700

        // The account UiTestServer creates (test data only).
        const val EMAIL = "robin@streethold.test"
        const val PASSWORD = "smoke-test-password"
        const val WORKOUT = "Smoke test run"
        const val TIMEOUT_MS = 15_000L
        const val MAP_TIMEOUT_MS = 60_000L
    }
}
