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

        // With no server, the session check finds it unreachable, so the place read is held back as offline.
        let unavailable = app.staticTexts["You're offline"]
        XCTAssertTrue(unavailable.waitForExistence(timeout: 10))

        app.buttons["Layers"].tap()
        XCTAssertTrue(app.staticTexts["Base map"].waitForExistence(timeout: 5))
        app.buttons["Close"].firstMatch.tap()
        XCTAssertTrue(unavailable.waitForExistence(timeout: 5))

        app.buttons["Close"].firstMatch.tap()
        XCTAssertTrue(app.textFields["Search nearby"].waitForExistence(timeout: 5))
    }
}
