import XCTest

/// The content sheet leaves the map usable behind it, and the layer selector stacks over it and closes back to it.
nonisolated final class ContentSheetTests: XCTestCase {
    @MainActor func testLayerSelectorOpensOverTheSheetAndCloses() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", "http://localhost:5000",
            "-session-token", "preview",
            "-url", "/place/node/1",
        ]
        app.launch()

        XCTAssertTrue(app.staticTexts["Place unavailable"].waitForExistence(timeout: 10))

        app.buttons["Layers"].tap()
        XCTAssertTrue(app.staticTexts["Base map"].waitForExistence(timeout: 5))
        app.buttons["Close"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Place unavailable"].waitForExistence(timeout: 5))

        app.buttons["Close"].firstMatch.tap()
        XCTAssertTrue(app.textFields["Search nearby"].waitForExistence(timeout: 5))
    }
}
