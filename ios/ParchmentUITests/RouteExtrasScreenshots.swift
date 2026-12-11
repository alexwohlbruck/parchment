import XCTest

/// 27b's live checks and screenshots against a stand-in that holds routes and layers in memory: `SERVER` names it,
/// `FIXTURE_SEED` seals the writes, `SCREENSHOT_DIR` and `PREFIX` name the files, `GPX` is the file to import.
nonisolated final class RouteExtrasScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String, sheet: String = "half", camera: String = "35.2105,-80.8280,14.5",
                                   extra: [String] = []) -> XCUIApplication {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5127", "-session-token", "fixture",
                               "-fixture-seed", env["FIXTURE_SEED"] ?? String(repeating: "27", count: 32), "-url", url, "-sheet", sheet,
                               "-camera", camera] + extra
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

    /// 27c: a hilly ride in San Francisco, built and opened to its insights.
    @MainActor private func hillyRide() -> XCUIApplication {
        let app = launch("/routes/new", camera: "37.7570,-122.4440,14")
        XCTAssertTrue(app.staticTexts["Create a route"].waitForExistence(timeout: 15))
        app.segmentedControls.firstMatch.buttons.element(boundBy: 1).tap()
        tapMap(app, 0.2, 0.3)
        tapMap(app, 0.55, 0.12)
        tapMap(app, 0.8, 0.32)
        sleep(8)
        try? capture("drawn")
        app.swipeUp(); sleep(2)
        for _ in 0..<5 where !app.staticTexts["Turns"].isHittable { scroll(app) }
        XCTAssertTrue(app.staticTexts["Climbs"].exists)
        return app
    }

    /// A slow drag up the sheet's list, which a fling doesn't always scroll.
    @MainActor private func scroll(_ app: XCUIApplication) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.9))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45)),
                   withVelocity: 600, thenHoldForDuration: 0.1)
        sleep(1)
    }

    /// Drags the sheet down so the map shows.
    @MainActor private func lowerSheet(_ app: XCUIApplication) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.09))
            .press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7)))
        sleep(3)
    }

    @MainActor func test5Climbs() throws {
        let app = hillyRide()
        try capture("climbs")
        app.staticTexts.matching(NSPredicate(format: "label CONTAINS ' at ' AND label CONTAINS '%' AND NOT label BEGINSWITH '+'")).firstMatch.tap()
        sleep(3)
        try capture("climb-picked")
        lowerSheet(app)
        try capture("climb-map")
    }

    @MainActor func test7Turns() throws {
        let app = hillyRide()
        app.staticTexts["Turns"].firstMatch.tap()
        sleep(1)
        for _ in 0..<2 { scroll(app) }
        try capture("turns")
        app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'onto'")).element(boundBy: 2).tap()
        sleep(3)
        lowerSheet(app)
        try capture("turn-map")
    }

    /// Touch places under the crosshair with Add point; a pointer clicks where the point goes.
    @MainActor func test8Placement() throws {
        let touch = launch("/routes/new", camera: "37.7570,-122.4440,14")
        let add = touch.buttons["Add point"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        try capture("placement-touch-empty")
        add.tap(); sleep(1)
        touch.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.3))
            .press(forDuration: 0.05, thenDragTo: touch.coordinate(withNormalizedOffset: CGVector(dx: 0.35, dy: 0.18)))
        sleep(2)
        add.tap()
        sleep(6)
        try capture("placement-touch")
        touch.terminate()

        let pointer = launch("/routes/new", camera: "37.7570,-122.4440,14", extra: ["-placement-input", "pointer"])
        XCTAssertTrue(pointer.staticTexts["Create a route"].waitForExistence(timeout: 15))
        tapMap(pointer, 0.25, 0.3)
        tapMap(pointer, 0.7, 0.15)
        sleep(6)
        XCTAssertFalse(pointer.buttons["Add point"].exists)
        try capture("placement-pointer")
    }

    @MainActor func test6ImagerySource() throws {
        let app = launch("/settings/appearance#satellite-imagery", sheet: "full")
        let add = app.buttons["Add"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap(); sleep(1)
        try capture("imagery-menu")
        app.buttons["New source…"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["New imagery source"].waitForExistence(timeout: 10) || app.navigationBars.firstMatch.exists)
        sleep(2)
        try capture("imagery-editor")
    }
}

private extension String {
    func repeated(_ count: Int) -> String { String(repeating: self, count: count) }
}
