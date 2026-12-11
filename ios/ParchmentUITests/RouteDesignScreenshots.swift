import XCTest

/// The routes and layers design pass's shots, against a stand-in that holds routes and layers in memory: `SERVER` names
/// it, `SCREENSHOT_DIR` and `PREFIX` name the files, `EXTRA` adds launch arguments (`-dynamic-type ax5`), `GPX` is the
/// file to import. `SCRUB_MARK` is a file written while a finger rests on the chart, for an outside screen capture.
nonisolated final class RouteDesignScreenshots: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func launch(_ url: String, sheet: String = "half", extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5139", "-session-token", "fixture",
                               "-fixture-seed", String(repeating: "27", count: 32), "-url", url, "-sheet", sheet,
                               "-camera", "35.2105,-80.8280,14.5"]
            + extra + (env["EXTRA"]?.split(separator: " ").map(String.init) ?? [])
        app.launch()
        sleep(6)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = env["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation
            .write(to: URL(fileURLWithPath: directory).appending(path: "\(env["PREFIX"] ?? "ios")-\(name).png"))
    }

    @MainActor private func tapMap(_ app: XCUIApplication, _ x: CGFloat, _ y: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).tap()
        sleep(2)
    }

    @MainActor private func draw(_ app: XCUIApplication) {
        tapMap(app, 0.3, 0.12)
        tapMap(app, 0.7, 0.2)
        tapMap(app, 0.45, 0.36)
        sleep(6)
    }

    @MainActor private func save(_ app: XCUIApplication, as title: String) {
        app.buttons["Save route"].firstMatch.tap(); sleep(2)
        let name = app.textFields["Route name"].firstMatch
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 60) + title)
    }

    /// The builder from empty to saved, and a second route with a long name for the list.
    @MainActor func test1Builder() throws {
        var app = launch("/routes/new")
        XCTAssertTrue(app.staticTexts["Create a route"].waitForExistence(timeout: 15))
        try capture("builder-empty")
        app.segmentedControls.firstMatch.buttons.element(boundBy: 1).tap()
        draw(app)
        try capture("builder-route")
        app.swipeUp(); sleep(2)
        try capture("builder-insights")
        let chart = app.otherElements["Elevation along the route"].firstMatch
        if chart.exists, let mark = env["SCRUB_MARK"] {
            FileManager.default.createFile(atPath: mark, contents: nil)
            chart.coordinate(withNormalizedOffset: CGVector(dx: 0.55, dy: 0.5)).press(forDuration: 6)
            try? FileManager.default.removeItem(atPath: mark)
        }
        guard env["SAVE"] != nil else { return }
        save(app, as: "Fixture loop")
        try capture("builder-save")
        app.buttons["Save"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Fixture loop"].waitForExistence(timeout: 20))

        app = launch("/routes/new")
        draw(app)
        save(app, as: "Little Sugar Creek Greenway out and back from Freedom Park to Midtown")
        app.buttons["Save"].firstMatch.tap()
        sleep(6)
    }

    @MainActor func test2RoutesTab() throws {
        let app = launch("/library/routes")
        sleep(3)
        try capture("routes-list")
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Fixture loop'")).firstMatch
        guard row.waitForExistence(timeout: 5) else { return }
        row.tap(); sleep(5)
        try capture("route-page")
        app.swipeUp(); sleep(2)
        try capture("route-page-full")
    }

    @MainActor func test3LongRoute() throws {
        let app = launch("/library/routes")
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Little Sugar'")).firstMatch
        guard row.waitForExistence(timeout: 10) else { return }
        row.tap(); sleep(5)
        try capture("route-page-long")
    }

    @MainActor func test4Import() throws {
        let app = launch("/library/routes", sheet: "full", extra: ["-route-import", env["GPX"] ?? "/tmp/parchment-design-routes/greenway.gpx"])
        XCTAssertTrue(app.buttons["Open in route builder"].waitForExistence(timeout: 15))
        try capture("import-dialog")
    }

    @MainActor func test5LayerEditor() throws {
        let app = launch("/layers/new")
        XCTAssertTrue(app.navigationBars.firstMatch.waitForExistence(timeout: 15))
        try capture("layer-source-half")
        let name = app.textFields["Layer name"].firstMatch
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText("OpenStreetMap tiles")
        sleep(1)
        try capture("layer-name-focused")
        let tiles = app.textFields.matching(NSPredicate(format: "placeholderValue CONTAINS '{z}'")).firstMatch
        XCTAssertTrue(tiles.waitForExistence(timeout: 5))
        tiles.tap()
        tiles.typeText("https://tile.openstreetmap.org/{z}/{x}/{y}.png\n")
        sleep(3)
        try capture("layer-source")
        app.buttons["Style"].firstMatch.tap(); sleep(1)
        try capture("layer-style")
        app.buttons["Options"].firstMatch.tap(); sleep(1)
        try capture("layer-options")
        app.buttons["Source"].firstMatch.tap(); sleep(1)
        app.swipeUp()
        app.buttons["Import from a style"].firstMatch.tap(); sleep(2)
        let paste = app.textViews.firstMatch.exists ? app.textViews.firstMatch : app.textFields["Paste style JSON…"]
        if paste.waitForExistence(timeout: 5) {
            paste.tap()
            paste.typeText(#"{"name":"Outdoors","sources":{"osm":{"type":"vector","url":"mapbox://mapbox.streets"},"dem":{"type":"raster-dem","tiles":["https://d/{z}/{x}/{y}"]}},"layers":[{"id":"roads","type":"line","source":"osm","source-layer":"road","layout":{"text-font":["Open Sans"]}},{"id":"relief","type":"hillshade","source":"dem"},{"id":"orphan","type":"fill","source":"gone"}]}"#)
            app.buttons["Read style"].firstMatch.tap(); sleep(1)
            try capture("layer-import")
            app.buttons["Close"].firstMatch.tap(); sleep(1)
        }
        guard env["SAVE"] != nil else { return }
        app.buttons["Save"].firstMatch.tap()
        sleep(6)
    }

    @MainActor func test6LayersSheet() throws {
        _ = launch("/", extra: ["-layers", "map"])
        sleep(4)
        try capture("layers-sheet")
    }
}
