import XCTest

/// Delete account, Report and Block, and the locked-feature note, against the native test server. Set SERVER (full
/// access), LOCKED_SERVER (one started with `--revoke social:read,…`) and SCREENSHOT_DIR.
nonisolated final class StoreMustsScreenshots: XCTestCase {
    private let seed = "7061726368656e742d6e61746976652d746573742d7365727665722d73656564"
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func launch(server: String, url: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "native-test-session",
                               "-fixture-seed", seed, "-url", url]
        app.launch()
        return app
    }

    @MainActor private func shot(_ name: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        if let dir = env["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    @MainActor func testDeleteAccount() throws {
        let app = launch(server: env["SERVER"] ?? "http://localhost:8790", url: "/settings/account")
        let delete = app.buttons["Delete account"]
        XCTAssertTrue(app.buttons["Sessions"].waitForExistence(timeout: 15))
        for _ in 0..<8 where !delete.isHittable { app.swipeUp() }
        try shot("ios-delete-row")

        delete.tap()
        XCTAssertTrue(app.alerts.firstMatch.waitForExistence(timeout: 5))
        try shot("ios-delete-confirm")

        app.alerts.firstMatch.buttons["Delete account"].tap()
        XCTAssertTrue(app.staticTexts["Enter the 8-digit code we emailed you"].waitForExistence(timeout: 10))
        try shot("ios-delete-verify")
    }

    @MainActor func testReportAndBlock() throws {
        let app = launch(server: env["SERVER"] ?? "http://localhost:8790", url: "/lookout")
        let invitations = app.buttons["Invitations"]
        XCTAssertTrue(invitations.waitForExistence(timeout: 15))
        invitations.tap()
        let menu = app.buttons["Report"].firstMatch
        XCTAssertTrue(menu.waitForExistence(timeout: 10))
        menu.tap()
        sleep(1)
        try shot("ios-report-block-menu")

        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Report '")).firstMatch.tap()
        XCTAssertTrue(app.buttons["Send report"].waitForExistence(timeout: 5))
        try shot("ios-report-sheet")
        app.buttons["Cancel"].tap()

        menu.tap()
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Block '")).firstMatch.tap()
        XCTAssertTrue(app.alerts.firstMatch.waitForExistence(timeout: 5))
        try shot("ios-block-confirm")
    }

    @MainActor func testLockedFeature() throws {
        let app = launch(server: env["LOCKED_SERVER"] ?? "http://localhost:8791", url: "/lookout")
        XCTAssertTrue(app.staticTexts["Available on Parchment Basic"].waitForExistence(timeout: 15))
        try shot("ios-locked-feature")
    }
}
