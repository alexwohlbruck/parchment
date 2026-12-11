import XCTest

/// Settings → Appearance with the accent picker open, which a launch argument can't open.
nonisolated final class AccentScreenshot: XCTestCase {
    @MainActor func testAccentPicker() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-route", "appearance",
        ]
        app.launch()

        let color = app.buttons["Color"]
        XCTAssertTrue(color.waitForExistence(timeout: 10))
        color.tap()
        XCTAssertTrue(app.buttons["Ink"].waitForExistence(timeout: 5))
        sleep(1)

        let screenshot = XCUIScreen.main.screenshot()
        if let path = ProcessInfo.processInfo.environment["SCREENSHOT_PATH"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path))
        }
        add(XCTAttachment(screenshot: screenshot))
    }
}
