import XCTest

/// SwiftUI menus can't be opened from code, so the account menu screenshot is taken by tapping it.
nonisolated final class AccountMenuScreenshot: XCTestCase {
    @MainActor func testAccountMenu() throws {
        let server = "http://localhost:5000"
        let user = #"{"id":"preview","email":"magellan@parchment.app","firstName":"Ferdinand","lastName":"Magellan","alias":null,"picture":null}"#
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", server,
            "-session-token", "preview",
            "-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>",
        ]
        app.launch()

        let account = app.buttons["Account"]
        XCTAssertTrue(account.waitForExistence(timeout: 10))
        account.tap()
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5))
        sleep(1)

        let screenshot = XCUIScreen.main.screenshot()
        if let path = ProcessInfo.processInfo.environment["SCREENSHOT_PATH"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path))
        }
        add(XCTAttachment(screenshot: screenshot))
    }
}
