import XCTest

/// 27's screenshots. Point `SERVER` at a stand-in that answers the session and library with fixtures and proxies the
/// rest to production; `SCREENSHOT_DIR` and `PREFIX` (`ios-light-phone`, …) name the files.
nonisolated final class RouteBuilderLayerEditorScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String, sheet: String = "half") -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5077"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", url, "-sheet", sheet,
                                "-camera", "35.2205,-80.8430,14.5"]
        app.launch()
        sleep(6)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        let env = ProcessInfo.processInfo.environment
        guard let directory = env["SCREENSHOT_DIR"] else { return }
        let prefix = env["PREFIX"] ?? "ios"
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(prefix)-\(name).png"))
    }

    /// A point on the map above the half-height sheet, as fractions of the window.
    @MainActor private func map(_ app: XCUIApplication, _ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y))
    }

    @MainActor func testBuilder() throws {
        let app = launch("/routes/new")
        XCTAssertTrue(app.staticTexts["Create a route"].waitForExistence(timeout: 15))
        try capture("builder-empty")
        map(app, 0.3, 0.2).tap(); sleep(2)
        map(app, 0.65, 0.28).tap(); sleep(2)
        map(app, 0.5, 0.4).tap(); sleep(6)
        try capture("builder-route")
        app.buttons["Cycling"].firstMatch.tap(); sleep(5)
        try capture("builder-cycling")
        map(app, 0.65, 0.28).tap(); sleep(1)
        try capture("builder-point-menu")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.05)).tap(); sleep(1)
        app.buttons["Out & back"].firstMatch.tap(); sleep(6)
        try capture("builder-loop")
        app.buttons["Save route"].firstMatch.tap(); sleep(2)
        try capture("builder-save")
    }

    @MainActor func testLayerEditor() throws {
        let app = launch("/layers/new", sheet: "full")
        XCTAssertTrue(app.staticTexts["New layer"].waitForExistence(timeout: 15))
        try capture("layer-source")
        let field = app.textFields.matching(NSPredicate(format: "placeholderValue CONTAINS '{z}'")).firstMatch
        if field.waitForExistence(timeout: 5) {
            field.tap()
            field.typeText("https://tile.openstreetmap.org/{z}/{x}/{y}.png\n")
        }
        app.buttons["Style"].firstMatch.tap(); sleep(1)
        try capture("layer-style")
        app.buttons["Options"].firstMatch.tap(); sleep(1)
        try capture("layer-options")
        app.buttons["Source"].firstMatch.tap(); sleep(1)
        app.swipeUp()
        app.buttons["Import from a style"].firstMatch.tap(); sleep(2)
        let paste = app.textFields["Paste style JSON…"].exists ? app.textFields["Paste style JSON…"] : app.textViews["Paste style JSON…"]
        XCTAssertTrue(paste.waitForExistence(timeout: 5))
        paste.tap()
        paste.typeText(#"{"name":"Outdoors","sources":{"osm":{"type":"vector","url":"mapbox://mapbox.streets"},"dem":{"type":"raster-dem","tiles":["https://d/{z}/{x}/{y}"]}},"layers":[{"id":"roads","type":"line","source":"osm","source-layer":"road","layout":{"text-font":["Open Sans"]}},{"id":"relief","type":"hillshade","source":"dem"},{"id":"orphan","type":"fill","source":"gone"}]}"#)
        app.buttons["Read style"].firstMatch.tap(); sleep(1)
        try capture("layer-import")
    }

    @MainActor func testLayerPreview() throws {
        let app = launch("/layers/lay-fixture-1/edit", sheet: "half")
        XCTAssertTrue(app.staticTexts["Edit layer"].waitForExistence(timeout: 15))
        sleep(6)
        try capture("layer-preview")
    }
}
