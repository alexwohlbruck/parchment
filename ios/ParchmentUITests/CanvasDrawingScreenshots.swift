import XCTest

/// 17c's drawing checks and screenshots against the throwaway proxy's fixture canvas (`SERVER`, `SCREENSHOT_DIR`).
/// Map points are in screen points on an iPhone 17 Pro with the editor sheet at half height.
nonisolated final class CanvasDrawingScreenshots: XCTestCase {
    @MainActor private func launch() -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8793"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", "/canvases/cv-fixture1", "-sheet", "half"]
        app.launch()
        let ready = app.buttons["Select"].waitForExistence(timeout: 20)
        if !ready { try? app.debugDescription.write(toFile: "/tmp/ios-17c/tree.txt", atomically: true, encoding: .utf8) }
        XCTAssertTrue(ready)
        sleep(3)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    /// A tool bar button by its name: the visible 44 pt one, not the keyboard shortcut of the same name.
    @MainActor private func tool(_ app: XCUIApplication, _ name: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name)).allElementsBoundByIndex
            .first { $0.frame.height >= 40 } ?? app.buttons[name].firstMatch
    }

    @MainActor private func point(_ app: XCUIApplication, _ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x, dy: y))
    }

    /// Street view coverage left on by earlier testing covers the streets in dots; this turns it off for the shots.
    @MainActor func testCoverageOff() throws {
        let app = launch()
        let control = app.buttons["Street view"]
        if control.exists, control.isSelected { control.tap() }
    }


    @MainActor func testLineToolbar() throws {
        let app = launch()
        tool(app, "Line").tap()
        XCTAssertTrue(app.staticTexts["Tap to add points"].waitForExistence(timeout: 5))
        try capture("light-canvas-toolbar")
        app.buttons["More options"].firstMatch.tap()
        sleep(1)
        try capture("light-canvas-style")
    }

    @MainActor func testShapeMenu() throws {
        let app = launch()
        tool(app, "Polygon").press(forDuration: 0.8)
        sleep(1); XCTAssertTrue(tool(app, "Rectangle").frame.height >= 40)
        try capture("light-canvas-toolbar-shapes")
    }

    @MainActor func testPolygonClosesOnItsFirstPoint() throws {
        let app = launch()
        tool(app, "Polygon").tap()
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
        tool(app, "Undo").tap()
        sleep(1)
        try capture("light-canvas-polygon-undone")
    }

    @MainActor func testTwoQuickTapsPlaceTwoPoints() throws {
        let app = launch()
        tool(app, "Line").tap()
        point(app, 150, 200).tap()
        point(app, 260, 260).tap()
        sleep(1)
        XCTAssertTrue(tool(app, "Done").isEnabled)
        tool(app, "Done").tap()
        sleep(1)
        try capture("light-canvas-line-done")
    }

    @MainActor func testPinThenUndoRedo() throws {
        let app = launch()
        tool(app, "Pin").tap()
        point(app, 200, 220).tap()
        point(app, 300, 180).tap()
        sleep(1)
        try capture("light-canvas-pins")
        tool(app, "Undo").tap()
        sleep(1)
        tool(app, "Redo").tap()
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
        tool(app, "Text").press(forDuration: 0.8)
        tool(app, "Note").tap()
        point(app, 200, 200).tap()
        sleep(1)
        app.textViews.firstMatch.typeText("Bring a blanket")
        try capture("light-canvas-text")
    }

    @MainActor func testRouteSnaps() throws {
        let app = launch()
        tool(app, "Line").press(forDuration: 0.8)
        tool(app, "Route").tap()
        point(app, 120, 180).tap()
        sleep(1)
        point(app, 300, 260).tap()
        sleep(6)
        try capture("light-canvas-route")
        tool(app, "Done").tap()
        sleep(1)
    }

    @MainActor func testTravelTime() throws {
        let app = launch()
        tool(app, "Polygon").press(forDuration: 0.8)
        tool(app, "Travel time").tap()
        point(app, 200, 240).tap()
        sleep(12)
        try capture("light-canvas-isochrone")
    }

    @MainActor func testDoodle() throws {
        let app = launch()
        tool(app, "Doodle").tap()
        point(app, 100, 200).press(forDuration: 0.05, thenDragTo: point(app, 300, 320))
        sleep(1)
        try capture("light-canvas-doodle")
    }

    @MainActor func testLiftMovesAMark() throws {
        let app = launch()
        point(app, 205, 294).press(forDuration: 0.6, thenDragTo: point(app, 260, 200))
        sleep(1)
        try capture("light-canvas-lifted")
        tool(app, "Undo").tap()
        sleep(1)
    }
}
