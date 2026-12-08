import XCTest

/// 17c's drawing checks and screenshots against the throwaway proxy's fixture canvas (`SERVER`, `SCREENSHOT_DIR`).
/// Map points are in screen points on an iPhone 17 Pro with the editor sheet at half height.
nonisolated final class CanvasDrawingScreenshots: XCTestCase {
    @MainActor private func launch() -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8793"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", "/canvases/cv-fixture1", "-sheet", "half"]
        app.launch()
        XCTAssertTrue(app.buttons["Pin"].waitForExistence(timeout: 20))
        sleep(3)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    @MainActor private func point(_ app: XCUIApplication, _ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x, dy: y))
    }

    @MainActor func testLineToolbar() throws {
        let app = launch()
        app.buttons["Line"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Tap to add points"].waitForExistence(timeout: 5))
        try capture("light-canvas-toolbar")
        app.buttons["More options"].firstMatch.tap()
        sleep(1)
        try capture("light-canvas-style")
    }

    @MainActor func testShapeMenu() throws {
        let app = launch()
        app.buttons["Polygon"].firstMatch.press(forDuration: 0.8)
        XCTAssertTrue(app.buttons["Rectangle"].waitForExistence(timeout: 5))
        try capture("light-canvas-toolbar-shapes")
    }

    @MainActor func testPolygonClosesOnItsFirstPoint() throws {
        let app = launch()
        app.buttons["Polygon"].firstMatch.tap()
        point(app, 250, 150).tap()
        sleep(1)
        point(app, 330, 230).tap()
        sleep(1)
        point(app, 230, 280).tap()
        sleep(1)
        XCTAssertFalse(app.staticTexts["Tap the corners, then the first one to close"].exists)
        try capture("light-canvas-drawing-polygon")
        point(app, 250, 150).tap()
        sleep(2)
        XCTAssertTrue(app.staticTexts["Polygon"].waitForExistence(timeout: 5))
        try capture("light-canvas-polygon-committed")
        app.buttons["Undo"].firstMatch.tap()
        sleep(1)
        try capture("light-canvas-polygon-undone")
    }

    @MainActor func testTwoQuickTapsPlaceTwoPoints() throws {
        let app = launch()
        app.buttons["Line"].firstMatch.tap()
        point(app, 150, 200).tap()
        point(app, 260, 260).tap()
        sleep(1)
        XCTAssertTrue(app.buttons["Done"].isEnabled)
        app.buttons["Done"].firstMatch.tap()
        sleep(1)
        try capture("light-canvas-line-done")
    }

    @MainActor func testPinThenUndoRedo() throws {
        let app = launch()
        app.buttons["Pin"].firstMatch.tap()
        point(app, 200, 220).tap()
        point(app, 300, 180).tap()
        sleep(1)
        try capture("light-canvas-pins")
        app.buttons["Undo"].firstMatch.tap()
        sleep(1)
        app.buttons["Redo"].firstMatch.tap()
        sleep(1)
    }

    @MainActor func testMarkPageAndHandles() throws {
        let app = launch()
        app.staticTexts["Romare Bearden Park"].firstMatch.tap()
        XCTAssertTrue(app.navigationBars["Romare Bearden Park"].waitForExistence(timeout: 5))
        try capture("light-canvas-mark-page")
    }

    @MainActor func testMarkMenu() throws {
        let app = launch()
        point(app, 205, 294).press(forDuration: 0.8)
        sleep(1)
        try capture("light-canvas-mark-menu")
    }

    @MainActor func testNoteTyping() throws {
        let app = launch()
        app.buttons["Text"].firstMatch.press(forDuration: 0.8)
        app.buttons["Note"].firstMatch.tap()
        point(app, 200, 200).tap()
        sleep(1)
        app.typeText("Bring a blanket")
        try capture("light-canvas-text")
    }
}
