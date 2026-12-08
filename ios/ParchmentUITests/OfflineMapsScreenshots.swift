import XCTest

/// 21b's checks and screenshots against the throwaway proxy (`SERVER`, `SCREENSHOT_DIR`): a small area in uptown
/// Charlotte downloaded for real, and the fixture areas for the list's states.
nonisolated final class OfflineMapsScreenshots: XCTestCase {
    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8795"
        let app = XCUIApplication()
        let scheme = ProcessInfo.processInfo.environment["APPEARANCE"] ?? "light"
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-color-scheme", scheme] + arguments
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    private func text(_ app: XCUIApplication, containing part: String) -> XCUIElement {
        app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", part)).firstMatch
    }

    /// Saves a ~1 km area at zoom 15 and waits for it to be ready.
    @MainActor func testDownloadAnArea() throws {
        let app = launch(["-url", "/offline-maps/new", "-camera", "35.2271,-80.8431,15"])
        let download = app.buttons["Download"]
        XCTAssertTrue(download.waitForExistence(timeout: 30))
        sleep(4)
        try capture("light-offline-new")
        download.tap()
        XCTAssertTrue(text(app, containing: "Saving").waitForExistence(timeout: 20))
        sleep(2)
        try capture("light-offline-saving")
        XCTAssertTrue(text(app, containing: "Transit times until").waitForExistence(timeout: 600))
        try capture("light-offline-ready")
    }

    @MainActor func testResumeTheArea() throws {
        let app = launch(["-url", "/offline-maps"])
        let resume = app.buttons["Resume"].firstMatch
        XCTAssertTrue(resume.waitForExistence(timeout: 20))
        resume.tap()
        XCTAssertTrue(text(app, containing: "Transit times until").waitForExistence(timeout: 600))
        try capture("light-offline-ready")
    }

    @MainActor func testEditTheArea() throws {
        let app = launch(["-url", "/offline-maps"])
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Transit times until")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 20))
        row.tap()
        XCTAssertTrue(app.buttons["Save changes"].waitForExistence(timeout: 10))
        sleep(3)
        try capture("light-offline-edit")
    }

    @MainActor func testDeleteTheArea() throws {
        let app = launch(["-url", "/offline-maps"])
        let more = app.buttons["More"].firstMatch
        XCTAssertTrue(more.waitForExistence(timeout: 20))
        more.tap()
        let delete = app.buttons["Delete"].firstMatch
        XCTAssertTrue(delete.waitForExistence(timeout: 5))
        delete.tap()
        let confirm = app.buttons.matching(NSPredicate(format: "label == %@", "Delete")).allElementsBoundByIndex.last
        XCTAssertNotNil(confirm)
        confirm?.tap()
        XCTAssertTrue(app.staticTexts["No offline maps yet"].waitForExistence(timeout: 20))
    }

    @MainActor func testFixtureList() throws {
        let app = launch(["-url", "/offline-maps", "-offline-fixture-areas", "YES"])
        XCTAssertTrue(app.staticTexts["Uptown"].waitForExistence(timeout: 20))
        sleep(4)
        try capture("\(ProcessInfo.processInfo.environment["APPEARANCE"] ?? "light")-offline-list")
        app.buttons["More"].firstMatch.tap()
        sleep(1)
        guard ProcessInfo.processInfo.environment["APPEARANCE"] == nil else { return }
        try capture("light-offline-list-menu")
        app.buttons["Keep for…"].firstMatch.tap()
        sleep(1)
        try capture("light-offline-keep-picker")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.15)).tap()
        sleep(1)
        app.buttons["More"].firstMatch.tap()
        sleep(1)
        app.buttons["Delete"].firstMatch.tap()
        sleep(1)
        try capture("light-offline-delete-confirm")
    }

    @MainActor func testNewInTheCurrentAppearance() throws {
        let app = launch(["-url", "/offline-maps/new", "-camera", "35.2271,-80.8431,13.5"])
        XCTAssertTrue(app.buttons["Download"].waitForExistence(timeout: 30))
        sleep(5)
        try capture("\(ProcessInfo.processInfo.environment["APPEARANCE"] ?? "light")-offline-new")
    }

    @MainActor func testTooLarge() throws {
        let app = launch(["-url", "/offline-maps/new", "-camera", "35.2271,-80.8431,7"])
        XCTAssertTrue(app.staticTexts["Zoom in to pick a smaller area"].waitForExistence(timeout: 30))
        sleep(3)
        try capture("light-offline-new-too-large")
    }
}
