import XCTest

/// Guidance on the watch with no phone (31k), against the native test server. Signs in by email, starts a trip to Work,
/// then follows the host's commands in `WATCH_CONTROL` (`WatchControl`) while the host replays the walk into the
/// simulator's location.
nonisolated final class WatchGuidanceUITests: XCTestCase {
    private let server = ProcessInfo.processInfo.environment["WATCH_SERVER"] ?? "http://localhost:8790"
    private let shots = ProcessInfo.processInfo.environment["WATCH_SHOTS"] ?? "/tmp/pm-31k-shots"
    private let folder = ProcessInfo.processInfo.environment["WATCH_CONTROL"] ?? "/tmp/pm-31k-control"
    /// The mode button to pick before Start, e.g. *Transit*.
    private let mode = ProcessInfo.processInfo.environment["WATCH_MODE"]

    @MainActor private func driver(_ app: XCUIApplication) -> WatchControl {
        WatchControl(app: app, folder: folder, shots: shots)
    }

    @MainActor func testGuidesAWalkWithNoPhone() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server,
                               "-watch-typed-email", "magellan@parchment.test", "-watch-typed-code", "12345678"]
        app.launch()
        let control = driver(app)

        let useEmail = app.buttons["Use email"]
        if useEmail.waitForExistence(timeout: 8) {
            useEmail.tap()
            XCTAssertTrue(app.textFields["Code"].waitForExistence(timeout: 10))
        }
        let work = app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Work'")).firstMatch
        XCTAssertTrue(work.waitForExistence(timeout: 15), "home fills from the server with no phone")
        control.allowLocation()
        work.tap()
        let start = app.buttons["Start"]
        XCTAssertTrue(start.waitForExistence(timeout: 15))
        if let mode {
            app.buttons[mode].tap()
            sleep(4)
            for _ in 0..<6 where !start.exists {
                XCUIDevice.shared.rotateDigitalCrown(delta: 0.3, velocity: 1)
                sleep(1)
            }
            XCTAssertTrue(start.waitForExistence(timeout: 15))
        }
        sleep(4)
        control.shot("31k-start")
        start.tap()
        control.allowLocation()
        control.run()
    }

    /// A trip started and walked by the app's own replay (`-watch-replay`), on a watch already signed in, so the host
    /// can send it to the background, bring it back and take shots while it guides. `WATCH_ARGS` are the launch arguments.
    @MainActor func testReplaysATrip() {
        let app = XCUIApplication()
        let extra = ProcessInfo.processInfo.environment["WATCH_ARGS"]?.split(separator: " ").map(String.init) ?? []
        app.launchArguments = ["-watch-server", server] + extra
        app.launch()
        let control = driver(app)
        control.allowLocation()
        control.allowNotifications()
        control.run()
    }

    /// *Guide on* from the account page, on a watch already signed in.
    @MainActor func testGuideOnSettings() {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server]
        app.launch()
        let account = app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Signed in'")).firstMatch
        for _ in 0..<12 where !account.isHittable {
            XCUIDevice.shared.rotateDigitalCrown(delta: 0.5, velocity: 1)
            sleep(1)
        }
        account.tap()
        let guideOn = app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Guide on'")).firstMatch
        XCTAssertTrue(guideOn.waitForExistence(timeout: 5))
        guideOn.tap()
        sleep(2)
        driver(app).shot("31k-guide-on")
        XCUIDevice.shared.rotateDigitalCrown(delta: 1, velocity: 1)
        sleep(1)
        driver(app).shot("31k-guide-on-lower")
    }
}
