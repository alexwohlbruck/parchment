import XCTest

/// The watch with no phone (31j): signs in by email, then home, search, directions and nearby against the native test
/// server (`bun scripts/native-test-server/index.ts`), with a screenshot at each step. Run on an unpaired simulator.
nonisolated final class WatchStandaloneUITests: XCTestCase {
    private let server = ProcessInfo.processInfo.environment["WATCH_SERVER"] ?? "http://localhost:8790"
    private let shots = ProcessInfo.processInfo.environment["WATCH_SHOTS"] ?? "/tmp/pm-31j-shots"

    @MainActor private func shot(_ name: String) {
        let url = URL(fileURLWithPath: shots).appendingPathComponent("\(name)-\(deviceTag).png")
        try? FileManager.default.createDirectory(atPath: shots, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: url)
    }

    private var deviceTag: String {
        ProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"].map { $0.contains("42") ? "42mm" : $0.contains("46") ? "46mm" : "watch" } ?? "watch"
    }

    /// The system's location prompt belongs to the watch's own shell, not the app.
    @MainActor private func allowLocation() {
        for id in ["com.apple.Carousel", "app.parchment.watchkitapp"] {
            let allow = XCUIApplication(bundleIdentifier: id).buttons["Allow While Using App"]
            if allow.waitForExistence(timeout: 3) { return allow.tap() }
        }
    }

    @MainActor func testSignInByEmailThenHomeSearchDirectionsAndNearby() {
        let app = XCUIApplication()
        // XCUITest can't open the watch's system input sheet, so the app submits these as if they were typed.
        app.launchArguments = ["-watch-server", server, "-watch-tile-manifest", "\(server)/tiles/raster/manifest",
                               "-watch-typed-email", "magellan@parchment.test", "-watch-typed-code", "12345678", "-watch-typed-search", "coffee"]
        app.launch()

        let useEmail = app.buttons["Use email"]
        XCTAssertTrue(useEmail.waitForExistence(timeout: 10), "a watch with no phone offers email first")
        XCTAssertFalse(app.buttons["Sign in on your phone"].exists)
        shot("31j-signed-out")

        useEmail.tap()
        XCTAssertTrue(app.textFields["Your email"].waitForExistence(timeout: 5))
        shot("31j-email")
        let codeField = app.textFields["Code"]
        XCTAssertTrue(codeField.waitForExistence(timeout: 10), "the code was emailed")
        shot("31j-code")

        let home = app.staticTexts["Home"].firstMatch
        XCTAssertTrue(home.waitForExistence(timeout: 15), "home fills from the server with no phone")
        allowLocation()
        sleep(4)
        shot("31j-home")
        app.swipeUp()
        sleep(1)
        shot("31j-home-lower")

        let nearby = app.buttons.containing(NSPredicate(format: "label CONTAINS 'Nearby departures'")).firstMatch
        XCTAssertTrue(nearby.waitForExistence(timeout: 5))
        nearby.tap()
        sleep(8)
        shot("31j-nearby")

        app.terminate()
        app.launch()
        XCTAssertTrue(home.waitForExistence(timeout: 10), "the watch stays signed in")
        app.buttons["Search"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Coffee"].firstMatch.waitForExistence(timeout: 5))
        shot("31j-search")
        sleep(8)
        shot("31j-results")

        let result = app.collectionViews.cells.element(boundBy: 0)
        XCTAssertTrue(result.waitForExistence(timeout: 10))
        result.tap()
        sleep(8)
        shot("31j-directions")

        app.terminate()
        app.launch()
        XCTAssertTrue(home.waitForExistence(timeout: 10))
        app.swipeUp()
        sleep(1)
        shot("31j-home-recents")
    }

    /// Nearby on a watch already signed in, wherever the simulator's location is set.
    @MainActor func testNearbyWithNoPhone() {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server]
        app.launch()
        XCTAssertTrue(app.staticTexts["Home"].firstMatch.waitForExistence(timeout: 10))
        let nearby = app.buttons.containing(NSPredicate(format: "label CONTAINS 'Nearby departures'")).firstMatch
        for _ in 0..<6 where !nearby.exists {
            XCUIDevice.shared.rotateDigitalCrown(delta: 0.15, velocity: 1)
            sleep(1)
        }
        XCTAssertTrue(nearby.waitForExistence(timeout: 5))
        nearby.tap()
        sleep(25)
        shot("31j-nearby-\(ProcessInfo.processInfo.environment["WATCH_PLACE"] ?? "here")")
    }
}
