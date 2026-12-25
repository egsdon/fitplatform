import XCTest

/// Not a test: takes the screens for the App Store's pictures, of the made-up runners of StoreTown.kt (the UI test
/// server with STORE=1). The workflow "Store pictures" runs it; everywhere else it is skipped.
final class StorePictures: XCTestCase {
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        try XCTSkipUnless(ProcessInfo.processInfo.environment["STORE"] == "1", "Only for the stores' pictures")
        continueAfterFailure = false
        addUIInterruptionMonitor(withDescription: "Password and permission prompts") { alert in
            for label in ["Not Now", "Never for This Website", "Allow While Using App", "Allow"] where alert.buttons[label].exists {
                alert.buttons[label].tap()
                return true
            }
            return false
        }
        app = XCUIApplication()
        app.launchArguments += ["-sky_living", "NO"]
        app.launch()
    }

    func testTakeThePictures() throws {
        _ = tagged("first-sign-in").waitForExistence(timeout: 60)
        Thread.sleep(forTimeInterval: 2)
        tap("first-sign-in")

        // Someone without a plan yet.
        signIn("mila@fitplatform.test")
        wait("allow-go", 60)
        tap("allow-go")
        allow("Allow While Using App", within: 20)
        allow("Allow", within: 20)
        wait("plan-goal-FIVE_K", 60)
        picture("5-questions")
        signOut()

        signIn("robin@fitplatform.test")
        wait("calendar-week", 60)
        picture("1-plan")
        tap("tab-Town")
        wait("town-sign", 60)
        // The map with its houses is drawn once.
        picture("3-town", after: 12)
        tap("town-sign")
        wait("street-lamps", 30)
        picture("4-street", after: 8)
        tap("back")
        tap("tab-You")
        wait("you-sky", 30)
        picture("7-year", after: 5)
        tap("tab-Feed")
        tap("open-people")
        wait("friends", 30)
        picture("8-friends", after: 5)
        tap("back")

        // A real recording: the workflow moves the simulator's place along the streets.
        tap("record")
        if tagged("record-allow").waitForExistence(timeout: 5) {
            tap("record-allow")
            allow("Allow While Using App")
        }
        tap("record-start")
        allow("Allow While Using App")
        wait("record-distance", 60)
        Thread.sleep(forTimeInterval: Double(ProcessInfo.processInfo.environment["RUN_SECONDS"] ?? "") ?? 420)
        picture("2-run", after: 0)
        tap("record-pause")
        tap("record-finish")
        wait("after-run", 60)
        picture("6-after", after: 12)
    }

    // MARK: - Steps

    private func signIn(_ email: String) {
        wait("auth-email", 30)
        tagged("auth-email").tap()
        app.typeText(email)
        tagged("auth-password").tap()
        app.typeText("smoke-test-password\n")
        // iOS may offer to save the password, over the page to be taken.
        for place in [app!, XCUIApplication(bundleIdentifier: "com.apple.springboard")] {
            let no = place.buttons["Not Now"]
            if no.waitForExistence(timeout: 4) { no.tap() }
        }
    }

    private func signOut() {
        tap("tab-You")
        tap("home-profile")
        wait("open-settings", 30)
        tap("open-settings")
        reveal("open-account")
        tap("open-account")
        reveal("sign-out")
        tap("sign-out")
    }

    /// iOS asks in a window of its own, over the app.
    private func allow(_ answer: String, within seconds: TimeInterval = 5) {
        let button = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons[answer]
        if button.waitForExistence(timeout: seconds) { button.tap() }
    }

    private func picture(_ name: String, after seconds: TimeInterval = 3) {
        Thread.sleep(forTimeInterval: seconds)
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    private func tagged(_ tag: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: tag).firstMatch
    }

    private func wait(_ tag: String, _ timeout: TimeInterval) {
        XCTAssertTrue(tagged(tag).waitForExistence(timeout: timeout), "Waited \(Int(timeout)) s for \(tag)")
    }

    private func tap(_ tag: String) {
        wait(tag, 30)
        Thread.sleep(forTimeInterval: 0.8)
        tagged(tag).tap()
    }

    private func reveal(_ tag: String) {
        for _ in 0..<10 where !(tagged(tag).exists && tagged(tag).isHittable) { app.swipeUp(velocity: .slow) }
    }
}
