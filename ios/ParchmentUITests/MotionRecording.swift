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

    /// A recent in the search list: the content sheet zooms out of its row, and the dashboard waits for it to finish.
    @MainActor func testRecentZoom() throws {
        let app = launch()
        let search = app.textFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 15))
        sleep(3)
        search.tap()
        let recent = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Romare Bearden'")).firstMatch
        XCTAssertTrue(recent.waitForExistence(timeout: 10))
        sleep(2)
        recent.tap()
        sleep(4)
        app.buttons["Close"].firstMatch.tap()
        sleep(3)
    }
}
