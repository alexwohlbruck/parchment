import XCTest

/// 27b's live checks and screenshots against a stand-in that holds routes and layers in memory: `SERVER` names it,
/// `FIXTURE_SEED` seals the writes, `SCREENSHOT_DIR` and `PREFIX` name the files, `GPX` is the file to import.
nonisolated final class RouteExtrasScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String, sheet: String = "half", extra: [String] = []) -> XCUIApplication {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5127", "-session-token", "fixture",
                               "-fixture-seed", env["FIXTURE_SEED"] ?? String(repeating: "27", count: 32), "-url", url, "-sheet", sheet,
                               "-camera", "35.2105,-80.8280,14.5"] + extra
        app.launch()
        sleep(6)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        let env = ProcessInfo.processInfo.environment
        guard let directory = env["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(env["PREFIX"] ?? "ios")-\(name).png"))
    }

    @MainActor private func tapMap(_ app: XCUIApplication, _ x: CGFloat, _ y: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).tap()
        sleep(2)
    }

    @MainActor func test1RouteSave() throws {
        let app = launch("/routes/new")
        XCTAssertTrue(app.staticTexts["Create a route"].waitForExistence(timeout: 15))
        app.segmentedControls.firstMatch.buttons.element(boundBy: 1).tap()
        tapMap(app, 0.3, 0.12)
        tapMap(app, 0.7, 0.2)
        tapMap(app, 0.45, 0.36)
        sleep(6)
        try capture("builder-arrows")
        app.swipeUp(); sleep(2)
        try capture("builder-insights")
        app.buttons["Save route"].firstMatch.tap(); sleep(2)
        let name = app.textFields["Route name"].firstMatch
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText(XCUIKeyboardKey.delete.rawValue.repeated(40) + "Fixture loop")
        app.buttons["Save"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Fixture loop"].waitForExistence(timeout: 20))
        sleep(4)
        try capture("route-page")
        app.swipeUp(); sleep(2)
        try capture("route-insights")
    }

    @MainActor func test3LayerSave() throws {
        let app = launch("/layers/new", sheet: "full")
        XCTAssertTrue(app.staticTexts["New layer"].waitForExistence(timeout: 15))
        let name = app.textFields["Layer name"].firstMatch
        name.tap()
        name.typeText("OpenStreetMap tiles")
        let tiles = app.textFields.matching(NSPredicate(format: "placeholderValue CONTAINS '{z}'")).firstMatch
        XCTAssertTrue(tiles.waitForExistence(timeout: 5))
        tiles.tap()
        tiles.typeText("https://tile.openstreetmap.org/{z}/{x}/{y}.png\n")
        app.buttons["Save"].firstMatch.tap()
        sleep(6)
        try capture("layer-saved")
    }

    @MainActor func test4LayersSheet() throws {
        _ = launch("/", sheet: "half", extra: ["-layers", "map"])
        sleep(4)
        try capture("layers-sheet-custom")
    }

    @MainActor func test2ImportDialog() throws {
        let gpx = ProcessInfo.processInfo.environment["GPX"] ?? "/tmp/parchment-27b/greenway.gpx"
        let app = launch("/library/routes", sheet: "full", extra: ["-route-import", gpx])
        XCTAssertTrue(app.buttons["Open in route builder"].waitForExistence(timeout: 15))
        try capture("import-dialog")
    }
}

private extension String {
    func repeated(_ count: Int) -> String { String(repeating: self, count: count) }
}
