import XCTest

/// The flows 00c's recordings show, driven at a reading pace while `simctl io recordVideo` runs: dashboard → search →
/// result → place → photo and back three times, and Settings → page → subpage and back. Needs the search proxy
/// (`SERVER`).
nonisolated final class MotionRecording: XCTestCase {
    @MainActor private func launch(_ arguments: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview", "-camera", "35.2271,-80.8431,15",
        ] + arguments
        app.launch()
        return app
    }

    @MainActor func testSearchToPhotoAndBack() throws {
        let app = launch()
        let search = app.textFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 15))
        sleep(4)
        search.tap()
        sleep(1)
        search.typeText("park\n")
        let result = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Romare Bearden'")).firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 40))
        sleep(2)
        result.tap()
        let photo = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'View photo 1'")).firstMatch
        XCTAssertTrue(photo.waitForExistence(timeout: 20))
        sleep(3)
        photo.tap()
        let close = app.buttons["Close"].firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 5))
        sleep(2)
        close.tap()
        sleep(2)
        app.buttons["Back"].firstMatch.tap()
        sleep(2)
        app.buttons["Close"].firstMatch.tap()
        sleep(3)
    }

    @MainActor func testSettingsPageAndSubpage() throws {
        let app = launch(["-url", "/settings"])
        let profile = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Admin'")).firstMatch
        XCTAssertTrue(profile.waitForExistence(timeout: 15))
        sleep(2)
        profile.tap()
        let sessions = app.buttons["Sessions"].firstMatch
        XCTAssertTrue(sessions.waitForExistence(timeout: 5))
        sleep(2)
        sessions.tap()
        sleep(2)
        app.navigationBars.buttons.element(boundBy: 0).tap()
        sleep(2)
        app.navigationBars.buttons.element(boundBy: 0).tap()
        sleep(2)
    }

    /// A recent on the full-height dashboard: the place sheet zooms out of its row while the dashboard drops to peek.
    /// Needs the native test server (`SERVER`, `FIXTURE_SEED`).
    @MainActor func testDashboardRecentOpens() throws {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:8790",
            "-session-token", "native-test-session", "-fixture-seed", env["FIXTURE_SEED"] ?? "",
            "-camera", "35.2271,-80.8431,15",
        ]
        app.launch()
        let search = app.textFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 20))
        sleep(3)
        let top = app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.05))
        search.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 0.05, thenDragTo: top)
        let recent = app.buttons.matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", env["RECENT_LABEL"] ?? "Discovery Place", "ago")).firstMatch
        XCTAssertTrue(recent.waitForExistence(timeout: 15))
        sleep(2)
        recent.tap()
        sleep(3)
        app.buttons["Close"].firstMatch.tap()
        sleep(2)
    }

    /// A recent in the search list: the content sheet zooms out of its row, and the dashboard waits for it to finish.
    @MainActor func testRecentZoom() throws {
        var arguments: [String] = []
        if let user = ProcessInfo.processInfo.environment["USER_JSON"], let server = ProcessInfo.processInfo.environment["SERVER"] {
            arguments += ["-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        let app = launch(arguments)
        let search = app.textFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 15))
        sleep(3)
        search.tap()
        let label = ProcessInfo.processInfo.environment["RECENT_LABEL"] ?? "Romare Bearden"
        let recent = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
        XCTAssertTrue(recent.waitForExistence(timeout: 10))
        sleep(2)
        recent.tap()
        sleep(4)
        app.buttons["Close"].firstMatch.tap()
        sleep(3)
    }

    /// A place pushed out of a collection's row and back: the sheet's back and close buttons stay put through the zoom.
    @MainActor func testPopIntoRow() throws {
        var arguments = ["-url", ProcessInfo.processInfo.environment["COLLECTION_URL"] ?? "/library/collections", "-sheet", "full"]
        if let user = ProcessInfo.processInfo.environment["USER_JSON"], let server = ProcessInfo.processInfo.environment["SERVER"] {
            arguments += ["-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        let app = launch(arguments)
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Waterbean'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 15))
        sleep(2)
        row.tap()
        sleep(3)
        app.buttons["Back"].firstMatch.tap()
        sleep(3)
    }

    /// A collection's place row pushes its place with a zoom, and Back zooms it into the row again; the sheet's Close
    /// stays put. Needs the library stand-in (`SERVER`, `USER_JSON`).
    @MainActor func testPlacePopIntoRow() throws {
        var arguments = ["-url", ProcessInfo.processInfo.environment["ROWS_URL"] ?? "/library/collections/col-food-0000000000000001"]
        if let user = ProcessInfo.processInfo.environment["USER_JSON"], let server = ProcessInfo.processInfo.environment["SERVER"] {
            arguments += ["-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        let app = launch(arguments)
        let label = ProcessInfo.processInfo.environment["RESULT_LABEL"] ?? "Waterbean"
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 30))
        sleep(3)
        for _ in 0..<2 {
            row.tap()
            sleep(3)
            app.buttons["Back"].firstMatch.tap()
            sleep(3)
        }
    }
}
