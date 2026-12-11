import XCTest

/// Touch placement on the canvas editor and a vehicle's location pick, under touch and under a pointer, against a
/// stand-in serving the fixture canvas and one vehicle (`SERVER`, `SCREENSHOT_DIR`).
nonisolated final class TouchPlacementScreenshots: XCTestCase {
    /// Lookout's Trackers tab, then the fixture vehicle's page and its Set location.
    @MainActor private func startPick(pointer: Bool) -> XCUIApplication {
        let app = launch("/lookout", pointer: pointer, extra: ["-lookout-tab", "trackers"])
        let row = app.staticTexts["Fixture car"].firstMatch
        if !row.waitForExistence(timeout: 20) { try? app.debugDescription.write(toFile: "/tmp/pm-tp/tree.txt", atomically: true, encoding: .utf8) }
        row.tap()
        sleep(2)
        let start = app.buttons["Set location"].firstMatch
        XCTAssertTrue(start.waitForExistence(timeout: 10))
        start.tap()
        sleep(2)
        return app
    }

    @MainActor private func launch(_ url: String, pointer: Bool, extra: [String] = []) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8793"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", url, "-sheet", "half"]
            + (pointer ? ["-placement-input", "pointer"] : []) + extra
        app.launch()
        sleep(6)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "ios-\(name).png"))
    }

    @MainActor private func tool(_ app: XCUIApplication, _ name: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name)).allElementsBoundByIndex
            .first { $0.frame.height >= 40 } ?? app.buttons[name].firstMatch
    }

    @MainActor private func pan(_ app: XCUIApplication, from: CGVector, to: CGVector) {
        app.coordinate(withNormalizedOffset: from).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: to))
        sleep(2)
    }

    @MainActor func testCanvasTouch() throws {
        let app = launch("/canvases/cv-fixture1", pointer: false)
        XCTAssertTrue(app.buttons["Select"].waitForExistence(timeout: 20))
        tool(app, "Line").tap()
        let add = app.buttons["Add point"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 5))
        try capture("canvas-touch-empty")
        add.tap()
        pan(app, from: CGVector(dx: 0.7, dy: 0.3), to: CGVector(dx: 0.4, dy: 0.2))
        add.tap()
        pan(app, from: CGVector(dx: 0.3, dy: 0.35), to: CGVector(dx: 0.45, dy: 0.15))
        try capture("canvas-touch")
    }

    @MainActor func testCanvasPointer() throws {
        let app = launch("/canvases/cv-fixture1", pointer: true)
        XCTAssertTrue(app.buttons["Select"].waitForExistence(timeout: 20))
        tool(app, "Line").tap()
        sleep(1)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.2)).tap()
        sleep(1)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.3)).tap()
        sleep(2)
        XCTAssertFalse(app.buttons["Add point"].exists)
        try capture("canvas-pointer")
    }

    @MainActor func testVehiclePickTouch() throws {
        let app = startPick(pointer: false)
        XCTAssertTrue(app.buttons["Set location"].firstMatch.waitForExistence(timeout: 5))
        try capture("vehicle-touch")
    }

    @MainActor func testVehiclePickPointer() throws {
        let app = startPick(pointer: true)
        pan(app, from: CGVector(dx: 0.5, dy: 0.25), to: CGVector(dx: 0.45, dy: 0.2))
        try capture("vehicle-pointer")
    }
}
