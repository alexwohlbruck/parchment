import XCTest

/// The map's attribution sheet over a landmark view, which lists the on-screen models' credits after the sources'.
nonisolated final class LandmarkScreenshots: XCTestCase {
    @MainActor func testAttributionSheet() throws {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-camera", env["CAMERA"] ?? "40.68890,-74.04427,17.1,150,58",
        ]
        app.launch()
        sleep(14)

        let button = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'about' OR label CONTAINS[c] 'attribution'")).firstMatch
        XCTAssertTrue(button.waitForExistence(timeout: 5))
        button.tap()
        let sheet = app.sheets.firstMatch
        XCTAssertTrue(sheet.waitForExistence(timeout: 5))
        print("ATTRIBUTION", sheet.buttons.allElementsBoundByIndex.map(\.label))

        let screenshot = XCUIScreen.main.screenshot()
        if let path = env["SCREENSHOT_PATH"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path))
        }
        add(XCTAttachment(screenshot: screenshot))
    }
}
