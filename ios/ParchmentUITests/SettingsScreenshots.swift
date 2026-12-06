import XCTest

/// Settings states a launch argument can't reach: menus, sheets and confirmations, opened by tapping.
/// Run against a server signed in with `-session-token`; `SCREENSHOT_DIR` names where the images go.
nonisolated final class SettingsScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String) -> XCUIApplication {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", env["SESSION_TOKEN"] ?? "preview",
            "-url", url,
        ]
        app.launch()
        return app
    }

    @MainActor private func save(_ name: String) throws {
        sleep(1)
        let screenshot = XCUIScreen.main.screenshot()
        if let dir = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    @MainActor func testEditName() throws {
        let app = launch("/settings/account")
        let edit = app.buttons["Edit"]
        XCTAssertTrue(edit.waitForExistence(timeout: 10))
        edit.tap()
        XCTAssertTrue(app.textFields["First name"].waitForExistence(timeout: 5))
        try save("light-account-edit-name")
    }

    @MainActor func testPhotoMenu() throws {
        let app = launch("/settings/account")
        let photo = app.buttons["Edit photo"]
        XCTAssertTrue(photo.waitForExistence(timeout: 10))
        photo.tap()
        XCTAssertTrue(app.buttons["Change photo"].waitForExistence(timeout: 5))
        try save("light-account-photo-menu")
    }

    @MainActor func testSessionsConfirm() throws {
        let app = launch("/settings/account#sessions")
        let trash = app.buttons.matching(identifier: "Sign out this session").element(boundBy: 1)
        XCTAssertTrue(trash.waitForExistence(timeout: 10))
        trash.tap()
        XCTAssertTrue(app.buttons["Sign out"].waitForExistence(timeout: 5))
        try save("light-sessions-confirm")
    }

    @MainActor func testBehaviorGridMenu() throws {
        let app = launch("/settings/behavior")
        let grid = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Snap to street grid")).firstMatch
        XCTAssertTrue(grid.waitForExistence(timeout: 10))
        grid.tap()
        XCTAssertTrue(app.buttons["All 90° rotations"].waitForExistence(timeout: 5))
        try save("light-behavior-grid-menu")
    }
}
