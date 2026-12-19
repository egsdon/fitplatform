import XCTest

/// End-to-end smoke test of the real app against a real backend: the UI test server
/// (`./gradlew :backend:uiTestServer`, see backend/.../uitest/UiTestServer.kt) on the Mac, which the
/// simulator reaches at localhost:8080. The Android app runs the same steps in SmokeTest.kt.
///
/// Elements are found by their Compose test tags (io.fitplatform.shared.ui.TestTags), which Compose
/// passes on to iOS as accessibility identifiers.
final class SmokeUITests: XCTestCase {
    // The account UiTestServer creates (test data only).
    private let email = "robin@fitplatform.test"
    private let password = "smoke-test-password"

    private var app: XCUIApplication!
    private var reported = Set<String>()
    private let firstSignInTimeout: TimeInterval = 60

    override func setUpWithError() throws {
        continueAfterFailure = false
        // A "save this password?" prompt would block the screen after signing in.
        addUIInterruptionMonitor(withDescription: "Password prompt") { alert in
            for label in ["Not Now", "Never for This Website"] where alert.buttons[label].exists {
                alert.buttons[label].tap()
                return true
            }
            return false
        }
        app = XCUIApplication()
        app.launch()
    }

    override func tearDownWithError() throws {
        // On failure: a screenshot and the element tree, kept in the test results.
        if let run = testRun, run.totalFailureCount > 0 {
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.lifetime = .keepAlways
            add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "Element tree"
            tree.lifetime = .keepAlways
            add(tree)
        }
    }

    func testSignInOpenTheRunAndItsMapSaveTheProfileSignOutAndDeleteAnAccount() throws {
        signIn()

        // Home greets the account holder once the profile has loaded. The first sign-in meets a cold server on a
        // runner still busy from the build: in CI it has taken 14 s, so this wait allows more.
        waitFor(labelContaining("Robin"), "the greeting on Home", timeout: firstSignInTimeout)
        // Today, from the calendar: the test account has no plan and its run was two days ago, so nothing; or, when
        // this test ran before against the same server, the workout it added below.
        let today = NSPredicate(format: "label == %@ OR label CONTAINS %@", "No plan yet", "Smoke test run")
        waitFor(app.descendants(matching: .any).matching(today).firstMatch, "today on Home", audit: true)

        // Activities: the seeded run and its detail screen.
        tap(tagged("tab-Activities"))
        tap(tagged("activity-card"), waitingFor: "the seeded run in the list", audit: true)

        // The map button appears only once the map has loaded its style and tiles from OpenFreeMap.
        waitFor(tagged("map-expand"), "the map to load", timeout: 60, audit: true)
        tap(tagged("map-expand"))
        tap(tagged("map-close"), waitingFor: "the full-screen map", audit: true)
        awaitGone(tagged("map-close"), "the full-screen map to close")
        reveal(labelled("Splits"), "the splits further down")
        tap(tagged("back"))

        // Calendar: this week, fetched from the server. Its totals card is a plain container, which iOS
        // does not expose by its tag, so wait for one of its texts.
        tap(tagged("tab-Calendar"))
        waitFor(labelled("Running done"), "this week on the calendar", audit: true)

        // A workout of your own: added from the week through the editor, then shown on its own page.
        let addWorkout = tagged("add-workout")
        reveal(addWorkout, "the Add a workout button")
        addWorkout.tap()
        let workoutName = tagged("workout-name")
        waitFor(workoutName, "the workout editor", audit: true)
        workoutName.tap()
        app.typeText("Smoke test run\n")
        let saveWorkout = tagged("save-workout")
        reveal(saveWorkout, "the Add to calendar button")
        saveWorkout.tap()
        waitFor(tagged("edit-workout"), "the new workout's page", audit: true)
        tap(tagged("back"))
        awaitGone(tagged("edit-workout"), "the workout's page to close")

        // The month: each day says what it is, today included. The switch is above, scrolled away.
        let monthMode = tagged("calendar-mode-month")
        reveal(monthMode, "the week and month switch", direction: .down)
        monthMode.tap()
        waitFor(labelContaining(", today"), "this month on the calendar", audit: true)

        // Coach: a review now. The test server's coach answers with a note.
        tap(tagged("tab-Coach"))
        waitFor(tagged("coach-review"), "the review button")
        tap(tagged("coach-review"))
        waitFor(labelContaining("Your week looks on track"), "the coach's note", audit: true)

        // Progress: weekly running from the server, this week picked to begin with.
        tap(tagged("tab-Progress"))
        waitFor(labelContaining("This week, so far"), "this week on the running chart", audit: true)

        // Profile: save a weight. One that differs from the stored one, so there is a change to save
        // even when the test runs again against the same server.
        tap(tagged("tab-Profile"))
        let weightField = tagged("profile-weight")
        waitFor(weightField, "the profile form", audit: true)
        let stored = (weightField.value as? String) ?? ""
        let weight = stored.hasPrefix("70") ? "71" : "70"
        replaceText(in: weightField, with: weight)
        let save = tagged("profile-save")
        reveal(save, "the Save button for the change")
        save.tap()  // reveal waits until the list has stopped moving
        waitFor(labelled("Profile saved."), "the save confirmation")

        // Sign out, sign back in: the weight is still there.
        let signOut = tagged("sign-out")
        reveal(signOut, "the sign-out button", direction: .down)
        signOut.tap()
        signIn()
        waitFor(labelContaining("Robin"), "Home after signing in again")
        tap(tagged("tab-Profile"))
        waitFor(tagged("profile-weight"), "the profile form after signing in again")
        let kept = (tagged("profile-weight").value as? String) ?? ""
        XCTAssertTrue(kept.hasPrefix(weight), "Expected the saved weight \(weight) after signing in again, found \"\(kept)\"")

        // Delete an account: a new one, so the seeded account is there for the next run.
        reveal(tagged("sign-out"), "the sign-out button", direction: .down)
        tagged("sign-out").tap()
        tap(tagged("auth-go-register"), waitingFor: "the sign-in screen")
        let newEmail = "smoke-\(Int(Date().timeIntervalSince1970))@fitplatform.test"
        tap(tagged("register-name"), waitingFor: "the register screen", audit: true)
        app.typeText("Deletable")
        tagged("register-email").tap()
        app.typeText(newEmail)
        tagged("register-password").tap()
        // Return sends the form, as the keyboard's Go key does.
        app.typeText(password + "\n")
        waitFor(labelContaining("Deletable"), "Home for the new account")
        tap(tagged("tab-Profile"))
        let delete = tagged("delete-account")
        waitFor(tagged("profile-weight"), "the profile form")
        reveal(delete, "the delete button")
        delete.tap()
        tap(tagged("delete-password"), waitingFor: "the delete dialog", audit: true)
        app.typeText(password + "\n")
        tap(tagged("delete-confirm"))
        // It is gone: signing in with it fails.
        let emailField = tagged("auth-email")
        waitFor(emailField, "the sign-in screen after deleting")
        emailField.tap()
        app.typeText(newEmail)
        tagged("auth-password").tap()
        app.typeText(password + "\n")
        waitFor(labelContaining("Invalid email or password"), "the sign-in error", audit: true)
    }

    // MARK: - Steps

    private func signIn() {
        let emailField = tagged("auth-email")
        waitFor(emailField, "the sign-in screen")
        emailField.tap()
        app.typeText(email)
        tagged("auth-password").tap()
        // Return signs in, as the keyboard's Go key does. (In the delete dialog it only closes the keyboard.)
        app.typeText(password + "\n")
    }

    private func replaceText(in field: XCUIElement, with text: String) {
        // Tap near the end so the cursor lands after any stored text, then delete it.
        field.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.5)).tap()
        let old = (field.value as? String) ?? ""
        if !old.isEmpty {
            app.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: old.count + 2))
        }
        app.typeText(text + "\n")
    }

    // MARK: - Finding and waiting

    private func tagged(_ tag: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: tag).firstMatch
    }

    private func labelled(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }

    private func labelContaining(_ text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    /// Network calls are not something XCUITest waits for, so wait for what they lead to. With [audit], then audit the
    /// screen: once per distinct screen, since each audit takes seconds.
    private func waitFor(_ element: XCUIElement, _ what: String, timeout: TimeInterval = 15, audit shouldAudit: Bool = false) {
        XCTAssertTrue(element.waitForExistence(timeout: timeout), "Waited \(Int(timeout)) s for \(what)")
        if shouldAudit { audit(what) }
    }

    /// Apple's accessibility audit of the screen as it is (iOS 17+): contrast, element descriptions, hit regions,
    /// clipped text, Dynamic Type and more. Each issue goes to the log once, as a line starting "A11Y", and fails the
    /// test unless [isAccepted] says it was looked at and let be. An audit the simulator can't finish in time is tried
    /// once more, then logged and skipped: that is the simulator's speed, not something on the screen.
    private func audit(_ what: String, again: Bool = true) {
        guard #available(iOS 17.0, *) else { return }
        do {
            try app.performAccessibilityAudit { issue in
                let accepted = self.isAccepted(issue)
                var at = "-"
                if let e = issue.element {
                    at = "type \(e.elementType.rawValue) id \"\(e.identifier)\" label \"\(e.label)\" frame \(e.frame)"
                }
                let line = "\(issue.compactDescription) | \(issue.detailedDescription) | \(at)"
                if self.reported.insert(line).inserted {
                    print("A11Y \(what) | \(accepted ? "accepted" : "FAILS") | type \(issue.auditType.rawValue) | \(line)")
                }
                return accepted  // false: XCTest fails the test with this issue
            }
            print("A11Y \(what) | audit done, \(reported.count) issue(s) so far")
        } catch {
            if again {
                print("A11Y \(what) | the audit could not run, trying once more: \(error)")
                audit(what, again: false)
            } else {
                print("A11Y \(what) | the audit could not run, skipped: \(error)")
            }
        }
    }

    /// The findings looked at and let be:
    /// - "Potentially inaccessible text" that names no element: Apple's guess, from the pixels, that some text isn't
    ///   exposed. It comes and goes between runs and screens. Where it shows every run, Progress's chart, the text
    ///   is the axis labels, which are drawn; each bar is read with its value and week instead.
    /// - The account's email address, shown on Profile, taken for a label that isn't human-readable.
    @available(iOS 17.0, *)
    private func isAccepted(_ issue: XCUIAccessibilityAuditIssue) -> Bool {
        switch issue.auditType {
        case .elementDetection: return issue.element == nil
        case .sufficientElementDescription: return issue.element?.label == email
        default: return false
        }
    }

    private func awaitGone(_ element: XCUIElement, _ what: String, timeout: TimeInterval = 15) {
        let gone = expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: element)
        XCTAssertEqual(XCTWaiter.wait(for: [gone], timeout: timeout), .completed, "Waited \(Int(timeout)) s for \(what)")
    }

    private func tap(_ element: XCUIElement, waitingFor what: String = "the element to tap", audit shouldAudit: Bool = false) {
        waitFor(element, what, audit: shouldAudit)
        waitUntilStill(element)
        element.tap()
    }

    /// Waits until the element stops moving. A tap on a list that is still moving only stops it, the way
    /// a finger on a scrolling list does; it does not press what is under it.
    private func waitUntilStill(_ element: XCUIElement, timeout: TimeInterval = 5) {
        var last = element.frame
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            Thread.sleep(forTimeInterval: 0.3)
            let now = element.frame
            if now == last { return }
            last = now
        }
    }

    private enum Direction { case up, down }

    /// Scrolls until the element is on screen. Compose lists only create rows as they scroll into view.
    /// Each drag holds still before lifting, so the list does not keep coasting after it.
    private func reveal(_ element: XCUIElement, _ what: String, direction: Direction = .up) {
        for _ in 0..<12 {
            if element.exists && element.isHittable {
                waitUntilStill(element)
                return
            }
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: direction == .up ? 0.7 : 0.3))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: direction == .up ? 0.35 : 0.65))
            start.press(forDuration: 0.05, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.5)
        }
        XCTFail("Scrolled but never reached \(what)")
    }
}
