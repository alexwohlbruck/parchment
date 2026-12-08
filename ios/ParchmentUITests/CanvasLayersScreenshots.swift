import XCTest

/// 17e's checks and screenshots against the throwaway proxy's fixture canvas and its `/fixtures/parks.geojson`.
nonisolated final class CanvasLayersScreenshots: XCTestCase {
    @MainActor private func launch() -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8793"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", "/canvases/cv-fixture1", "-sheet", "half"]
        app.launch()
        XCTAssertTrue(app.buttons["Select"].waitForExistence(timeout: 20))
        sleep(3)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    /// The stack's row of that name, not the legend's title of the same name.
    @MainActor private func row(_ app: XCUIApplication, _ name: String) -> XCUIElement {
        app.staticTexts.matching(identifier: name).allElementsBoundByIndex.last { $0.frame.minY > 500 } ?? app.staticTexts[name].firstMatch
    }

    @MainActor func testAddMenuAndSources() throws {
        let app = launch()
        app.buttons["Add a layer"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Data sources"].waitForExistence(timeout: 5))
        try capture("light-canvas-add-menu")
        app.buttons["Data sources"].tap()
        XCTAssertTrue(app.navigationBars["Data sources"].waitForExistence(timeout: 5))
        try capture("light-canvas-sources")
    }

    @MainActor func testLinkImportThenSettingsAndTable() throws {
        let app = launch()
        app.buttons["Add a layer"].firstMatch.tap()
        app.buttons["Data sources"].tap()
        XCTAssertTrue(app.navigationBars["Data sources"].waitForExistence(timeout: 5))
        app.swipeUp()
        let field = app.textFields["https://example.com/data.geojson"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText((ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8793") + "/fixtures/parks.geojson\n")
        XCTAssertTrue(app.staticTexts["parks"].firstMatch.waitForExistence(timeout: 10))
        try capture("light-canvas-imported")
        row(app, "parks").press(forDuration: 1.5)
        XCTAssertTrue(app.buttons["Edit layer"].firstMatch.waitForExistence(timeout: 5))
        app.buttons["Edit layer"].firstMatch.tap()
        XCTAssertTrue(app.navigationBars["Layer settings"].waitForExistence(timeout: 5))
        try capture("light-canvas-data-settings")
        app.navigationBars.buttons.firstMatch.tap()
        sleep(1)
        row(app, "parks").press(forDuration: 1.5)
        app.buttons["Show as table"].firstMatch.tap()
        sleep(1)
        try capture("light-canvas-table")
        app.staticTexts["Marshall Park"].firstMatch.tap()
        sleep(2)
        try capture("light-canvas-table-picked")
    }
}
