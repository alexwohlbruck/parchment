import XCTest

/// Settings → Appearance scrolled to the map sections, which a launch argument can't scroll to.
nonisolated final class AppearanceScreenshot: XCTestCase {
    @MainActor func testMapSections() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-route", "appearance",
        ]
        app.launch()

        let placeIcons = app.staticTexts["Place icons"]
        XCTAssertTrue(app.staticTexts["Map configuration"].waitForExistence(timeout: 10))
        app.swipeUp()
        XCTAssertTrue(placeIcons.waitForExistence(timeout: 5))
        sleep(1)

        let screenshot = XCUIScreen.main.screenshot()
        if let path = ProcessInfo.processInfo.environment["SCREENSHOT_PATH"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path))
        }
        add(XCTAttachment(screenshot: screenshot))
    }
}
