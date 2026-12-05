import XCTest

/// The content sheet leaves the map usable behind it, and stacks views with a way back.
nonisolated final class ContentSheetTests: XCTestCase {
    @MainActor func testMapControlsWorkBehindTheSheetAndBackReturns() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", "http://localhost:5000",
            "-session-token", "preview",
            "-url", "/place/node/1",
        ]
        app.launch()

        XCTAssertTrue(app.staticTexts["Place"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.buttons["BackButton"].exists)

        app.buttons["Layers"].tap()
        XCTAssertTrue(app.staticTexts["Library"].waitForExistence(timeout: 5))

        let back = app.buttons["BackButton"]
        XCTAssertTrue(back.waitForExistence(timeout: 5))
        back.tap()
        XCTAssertTrue(app.staticTexts["Place"].waitForExistence(timeout: 5))

        app.buttons["Close"].firstMatch.tap()
        XCTAssertTrue(app.textFields["Search nearby"].waitForExistence(timeout: 5))
    }
}
