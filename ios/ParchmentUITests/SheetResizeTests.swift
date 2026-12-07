import XCTest

/// Scrolling a sheet's content grows the sheet to its tallest detent before the content scrolls, and scrolling back
/// down from the top shrinks it again. Needs the place proxy (`SERVER`) for the mall fixture.
nonisolated final class SheetResizeTests: XCTestCase {
    @MainActor private func drag(_ app: XCUIApplication, from: CGFloat, to: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: from))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: to)))
        sleep(2)
    }

    @MainActor private func save(_ name: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        if let dir = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    @MainActor func testPlaceSheetGrowsBeforeScrolling() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview", "-url", "/place/way/184145758",
        ]
        app.launch()
        let directions = app.buttons["Directions"].firstMatch
        XCTAssertTrue(directions.waitForExistence(timeout: 20))
        sleep(3)
        let resting = directions.frame.minY
        drag(app, from: 0.85, to: 0.6)
        let grown = directions.frame.minY
        try save("sheet-resize-grown")
        XCTAssertLessThan(grown, resting - 100, "the sheet grows instead of scrolling its content")

        drag(app, from: 0.5, to: 0.75)
        XCTAssertGreaterThan(directions.frame.minY, grown + 100, "pulling down at the top shrinks the sheet")
        try save("sheet-resize-shrunk")
    }

}
