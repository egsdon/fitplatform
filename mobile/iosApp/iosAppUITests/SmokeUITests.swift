import XCTest

/// End-to-end smoke test of the real app against a real backend: the UI test server
/// (`./gradlew :backend:uiTestServer`, see backend/.../uitest/UiTestServer.kt) on the Mac, which the
/// simulator reaches at localhost:8080. The Android app runs the same steps in SmokeTest.kt.
///
/// Elements are found by their Compose test tags (io.streethold.shared.ui.TestTags), which Compose
/// passes on to iOS as accessibility identifiers.
final class SmokeUITests: XCTestCase {
    // The account UiTestServer creates (test data only).
    private let email = "robin@streethold.test"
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
        // The sky stands still: XCUITest waits for a screen to rest before every tap.
        app.launchArguments += ["-sky_living", "NO"]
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
        // A new phone opens with the dark town; one that ran this before, with the sign-in.
        let first = app.descendants(matching: .any).matching(NSPredicate(format: "identifier IN %@", ["first-sign-in", "auth-email"])).firstMatch
        waitFor(first, "the first page", timeout: firstSignInTimeout)
        // The sign the app opens with is over the page for about a second: a tap would only end it.
        Thread.sleep(forTimeInterval: 2)
        if tagged("first-sign-in").exists {
            audit("the dark town")
            tap(tagged("first-sign-in"))
        }
        signIn()

        // Asked once on each phone. The first sign-in meets a cold server on a runner still busy from the build: in CI
        // it has taken 14 s, so this wait allows more.
        let allow = tagged("allow-go")
        waitFor(allow, "the page about what the phone asks", timeout: firstSignInTimeout, audit: true)
        tap(allow)
        for title in ["Allow While Using App", "Allow"] { answer(title, within: 20) }

        // The app opens on its first tab: no plan yet, so it is Home, with the way to start one.
        waitFor(tagged("plan-goal-FIVE_K"), "the start of a plan on Plan", timeout: firstSignInTimeout, audit: true)

        // Town: the seeded run was two days ago, so today's card offers a plan.
        openTab("tab-Town")
        waitFor(tagged("home-today"), "today on Town", audit: true)

        // A run starts from the middle of the tab bar. Nothing is recorded here.
        tap(tagged("record"))
        waitFor(tagged("record-options"), "the page a run starts on")
        tap(tagged("back"))
        waitFor(tagged("tab-Town"), "Town again")

        // Your runs, from You: the seeded run and its detail screen.
        openTab("tab-You")
        reveal(tagged("open-runs"), "the way to your runs on You")
        tap(tagged("open-runs"))
        tap(tagged("activity-card"), waitingFor: "the seeded run in the list", audit: true)

        // The map button appears only once the map has loaded its style and tiles.
        waitFor(tagged("map-expand"), "the map to load", timeout: 60, audit: true)
        tap(tagged("map-expand"))
        tap(tagged("map-close"), waitingFor: "the full-screen map", audit: true)
        awaitGone(tagged("map-close"), "the full-screen map to close")
        reveal(labelContaining("Every kilometre"), "the splits further down")
        tap(tagged("back"))
        waitFor(tagged("activity-card"), "your runs again")
        tap(tagged("back"))

        // Plan: no plan yet, so the page for starting one.
        openTab("tab-Plan")
        waitFor(tagged("plan-goal-FIVE_K"), "the start of a plan again")

        // A workout of your own: started from a kind, named, then shown on its own page.
        tap(tagged("add-workout"))
        // Once in CI this tap was lost on a busy simulator too, as in openTab.
        if !tagged("start-easy").waitForExistence(timeout: 10) {
            print("LOST TAP add-workout")
            tap(tagged("add-workout"))
        }
        tap(tagged("start-easy"), waitingFor: "the kinds of workout", audit: true)
        tap(tagged("rename-workout"), waitingFor: "the workout editor", audit: true)
        let workoutName = tagged("workout-name")
        waitFor(workoutName, "the sheet with the workout's name", audit: true)
        replaceText(in: workoutName, with: "Smoke test run")
        tap(tagged("pick-use"))
        awaitGone(workoutName, "the sheet to close")
        let saveWorkout = tagged("save-workout")
        reveal(saveWorkout, "the Add to my plan button")
        saveWorkout.tap()
        awaitGone(saveWorkout, "the editor to close")
        waitFor(labelContaining("Smoke test run"), "the new workout's page", audit: true)
        reveal(tagged("edit-workout"), "the Edit button")
        tap(tagged("back"))
        awaitGone(tagged("edit-workout"), "the workout's page to close")

        // A plan for VO2max: what it is for is picked on Plan, the other answers are filled in already.
        let purpose = tagged("plan-goal-VO2MAX")
        reveal(purpose, "a purpose without a race")
        purpose.tap()
        let makePlan = tagged("new-plan")
        reveal(makePlan, "the Make a plan button")
        makePlan.tap()
        for step in 2...7 {
            waitFor(labelContaining("Step \(step) of 8"), "question \(step) of a new plan", audit: true)
            let next = tagged("plan-next")
            reveal(next, "the Next button")
            next.tap()
        }
        waitFor(labelContaining("Step 8 of 8"), "all the answers of a new plan", audit: true)
        let create = tagged("create-draft")
        reveal(create, "the button that makes the plan")
        create.tap()
        awaitGone(create, "the draft")
        let approve = tagged("approve-plan")
        reveal(approve, "the button that approves the plan")
        approve.tap()
        awaitGone(approve, "the plan to be approved")
        // The plan being built covers the page until it is tapped away.
        tap(tagged("plan-built"), waitingFor: "the plan built and on the calendar")
        awaitGone(tagged("plan-built"), "the plan's own page again")
        tap(tagged("back"))
        waitFor(tagged("calendar-week"), "this week on Plan", audit: true)

        // The month: each day says what it is, today included.
        let monthMode = tagged("calendar-mode-month")
        reveal(monthMode, "the week and month switch", direction: .down)
        monthMode.tap()
        waitFor(labelContaining(", today"), "this month on Plan", audit: true)

        // Body, from You: weekly running from the server, this week picked to begin with.
        openTab("tab-You")
        let body = tagged("open-body")
        reveal(body, "the way to Body on You")
        audit("the year on You")
        body.tap()
        reveal(labelContaining("This week, so far"), "this week on the running chart")
        audit("this week on the running chart")
        tap(tagged("back"))

        // Profile: another weight, picked on its wheel, then saved.
        openProfile()
        tap(tagged("profile-weight"))
        let use = tagged("pick-use")
        waitFor(use, "the weight wheel", audit: true)
        waitUntilStill(use)
        // The whole numbers are the column left of the middle, over the buttons; a row is 48 points.
        let wheel = app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: app.frame.midX - 40, dy: use.frame.minY - 80))
        wheel.press(forDuration: 0.05, thenDragTo: wheel.withOffset(CGVector(dx: 0, dy: -100)), withVelocity: .slow, thenHoldForDuration: 0.5)
        waitUntilStill(use)
        Thread.sleep(forTimeInterval: 1)  // the wheel settles on a number
        let weight = use.label.replacingOccurrences(of: "Use ", with: "")
        XCTAssertTrue(weight.hasSuffix("kg"), "Expected a weight on the button, found \"\(use.label)\"")
        use.tap()
        awaitGone(use, "the sheet to close")
        tap(tagged("profile-save"), waitingFor: "the save button")
        waitFor(labelContaining("Profile saved."), "the save confirmation")

        // Sign out, sign back in: the weight is still there.
        signOut()
        signIn()
        waitFor(tagged("tab-Plan"), "Plan after signing in again")
        openProfile()
        XCTAssertTrue(shows(weight), "Expected the saved weight \(weight) after signing in again")

        // Delete an account: a new one, so the seeded account is there for the next run.
        signOut()
        tap(tagged("auth-go-register"), waitingFor: "the sign-in screen")
        let newEmail = "smoke-\(Int(Date().timeIntervalSince1970))@streethold.test"
        tap(tagged("register-name"), waitingFor: "the register screen", audit: true)
        // The username is made from the name: this one's is as new as its email.
        app.typeText("Smoke\(Int(Date().timeIntervalSince1970))")
        tap(tagged("register-next"))
        waitFor(tagged("register-email"), "the second page of signing up", audit: true)
        tagged("register-email").tap()
        app.typeText(newEmail)
        tagged("register-password").tap()
        app.typeText(password)
        tagged("register-repeat").tap()
        // Return sends the form, as the keyboard's Go key does.
        app.typeText(password + "\n")
        // It says yes to the terms, and to the use of health data.
        for tag in ["agree-terms", "agree-health", "agree-go"] {
            let yes = tagged(tag)
            reveal(yes, "the terms: \(tag)")
            yes.tap()
        }
        // What it is here for: to compete, which leads to its friends.
        tap(tagged("welcome-COMPETE"), waitingFor: "the welcome page", audit: true)
        reveal(tagged("welcome-go"), "the button that goes on")
        tagged("welcome-go").tap()
        reveal(tagged("friends-invite"), "People after the welcome page")
        audit("People after the welcome page")
        tap(tagged("back"))
        openProfile()
        openAccount()
        let delete = tagged("delete-account")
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
        waitFor(labelContaining("Wrong username, email or password"), "the sign-in error", audit: true)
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

    /// From your picture on You, then down to the rows of the page.
    private func openProfile() {
        openTab("tab-You")
        tap(tagged("home-profile"))
        reveal(tagged("profile-weight"), "the profile")
        audit("the profile")
    }

    /// From the profile to the settings, whose account row has export and delete.
    private func openAccount() {
        tap(tagged("open-settings"))
        let row = tagged("open-account")
        waitFor(row, "the settings", audit: true)
        reveal(row, "the Account row")
        row.tap()
        waitFor(tagged("export-data"), "the account page", audit: true)
    }

    private func signOut() {
        tap(tagged("open-settings"))
        waitFor(tagged("open-account"), "the settings")
        let button = tagged("sign-out")
        reveal(button, "the sign-out button")
        button.tap()
    }

    /// Whether some element on screen says [text], as its label or its value.
    private func shows(_ text: String) -> Bool {
        let says = NSPredicate(format: "label CONTAINS %@ OR value CONTAINS %@", text, text)
        return app.descendants(matching: .any).matching(says).firstMatch.waitForExistence(timeout: 15)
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
        settle(what)
        // A finding fails the test without ending it, so one run shows them all.
        continueAfterFailure = true
        defer { continueAfterFailure = false }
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

    /// Waits until the page has stood still for half a second, for 8 seconds at most. A page still loading replaces its
    /// elements: the audit then blames ones already gone, and asking one of those can crash Compose 1.13
    /// (CMP-10615: AccessibilityElement.conformsToProtocol).
    private func settle(_ what: String) {
        let start = Date()
        var before: String?
        while Date().timeIntervalSince(start) < 8 {
            let now = (try? app.snapshot()).map { look($0) }
            if now != nil && now == before {
                print("A11Y \(what) | still after \(String(format: "%.1f", Date().timeIntervalSince(start))) s")
                return
            }
            before = now
            Thread.sleep(forTimeInterval: 0.5)
        }
        print("A11Y \(what) | still moving after 8 s")
    }

    private func look(_ element: XCUIElementSnapshot) -> String {
        "\(element.elementType.rawValue) \(element.identifier) \(element.label) \(element.frame)\n"
            + element.children.map { look($0) }.joined()
    }

    /// The findings looked at and let be:
    /// - "Potentially inaccessible text" that names no element: Apple's guess, from the pixels, that some text isn't
    ///   exposed. It comes and goes between runs and screens. Where it shows every run, Progress's chart, the text
    ///   is the axis labels, which are drawn; each bar is read with its value and week instead.
    /// - The email address of a test account, shown on Profile, taken for a label that isn't human-readable.
    /// - A row without a description that is scrolled off the screen: Compose describes only what can be seen.
    /// - A button too small to tap because the page's edge or the tab bar cuts it off: the rest of it is a scroll away.
    @available(iOS 17.0, *)
    private func isAccepted(_ issue: XCUIAccessibilityAuditIssue) -> Bool {
        switch issue.auditType {
        case .elementDetection: return issue.element == nil
        case .sufficientElementDescription:
            return issue.element.map { $0.label.hasSuffix("@streethold.test") || !app.frame.intersects($0.frame) } ?? false
        case .hitRegion: return issue.element.map { isCutOff($0.frame) } ?? onlyCutOffButtonsAreSmall()
        default: return false
        }
    }

    /// For a finding that doesn't say which button it means: whether all that are too small to tap are cut off.
    private func onlyCutOffButtonsAreSmall() -> Bool {
        let small = app.buttons.allElementsBoundByIndex.map(\.frame).filter { !$0.isEmpty && ($0.width < 44 || $0.height < 44) }
        print("A11Y small buttons: \(small)")
        return !small.isEmpty && small.allSatisfy { isCutOff($0) }
    }

    private func isCutOff(_ frame: CGRect) -> Bool {
        let pages = app.scrollViews.allElementsBoundByIndex.map(\.frame)
        if pages.contains(where: { abs(frame.maxY - $0.maxY) < 1 || abs(frame.minY - $0.minY) < 1 }) { return true }
        // A page with tabs ends where they begin, which its own frame may not say.
        let tab = tagged("tab-Town")
        let tabs = tab.exists ? tab.frame : nil
        if let tabs, abs(frame.maxY - tabs.minY) < 1 { return true }
        print("A11Y not cut off: \(frame), pages \(pages), tabs \(String(describing: tabs))")
        return false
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

    /// Opens one of the app's tabs. In CI a tap on one once had no effect, on a simulator still busy after signing in:
    /// a tab that isn't chosen 10 s later is tapped once more, and the log says so with a line starting "LOST TAP".
    private func openTab(_ tag: String) {
        let tab = tagged(tag)
        tap(tab)
        let chosen = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isSelected == true"), object: tab)
        if XCTWaiter.wait(for: [chosen], timeout: 10) == .completed { return }
        print("LOST TAP \(tag)")
        tap(tab)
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

    /// Scrolls until the element is on screen: towards it once it exists, and in [direction] until then. Compose lists only
    /// create rows as they scroll into view.
    /// Each drag holds still before lifting, so the list does not keep coasting after it.
    private func reveal(_ element: XCUIElement, _ what: String, direction: Direction = .up) {
        for _ in 0..<12 {
            if element.exists && element.isHittable {
                waitUntilStill(element)
                return
            }
            let way: Direction = element.exists && !element.frame.isEmpty ? (element.frame.midY > app.frame.midY ? .up : .down) : direction
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: way == .up ? 0.7 : 0.3))
            let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: way == .up ? 0.35 : 0.65))
            start.press(forDuration: 0.05, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.5)
        }
        XCTFail("Scrolled but never reached \(what)")
    }
}

extension XCTestCase {
    /// Answers a question of the phone's own. A tap while it is still sliding in has no effect, so it is tapped until it
    /// is gone.
    func answer(_ title: String, within seconds: TimeInterval) {
        let button = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons[title]
        guard button.waitForExistence(timeout: seconds) else { return }
        for _ in 0..<5 where button.exists {
            button.tap()
            let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: button)
            if XCTWaiter.wait(for: [gone], timeout: 3) == .completed { return }
        }
    }
}
