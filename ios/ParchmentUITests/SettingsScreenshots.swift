import XCTest

/// Settings states a launch argument can't reach: menus, sheets and confirmations, opened by tapping.
/// Run against a server signed in with `-session-token`; `SCREENSHOT_DIR` names where the images go.
nonisolated final class SettingsScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String, arguments: [String] = []) -> XCUIApplication {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", env["SESSION_TOKEN"] ?? "preview",
            "-url", url,
        ] + arguments
        app.launch()
        return app
    }

    @MainActor private func save(_ name: String, settle: UInt32 = 1) throws {
        sleep(settle)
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
        let photo = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Edit photo")).firstMatch
        XCTAssertTrue(photo.waitForExistence(timeout: 10))
        photo.tap()
        XCTAssertTrue(app.buttons["Change photo"].waitForExistence(timeout: 5))
        try save("light-account-photo-menu")
    }

    @MainActor func testSessionsConfirm() throws {
        let app = launch("/settings/account#sessions")
        let row = app.staticTexts["Mac OS · Chrome"]
        XCTAssertTrue(row.waitForExistence(timeout: 10))
        row.swipeLeft()
        app.buttons["Sign out this session"].tap()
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

    @MainActor func testSyncScopeMenu() throws {
        let app = launch("/settings/behavior", arguments: ["-device-only-settings", #""[]""#])
        let scope = app.buttons["All your devices"].firstMatch
        XCTAssertTrue(scope.waitForExistence(timeout: 10))
        scope.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        XCTAssertTrue(app.buttons["Only this device"].waitForExistence(timeout: 5))
        try save("light-sync-scope-menu")

        app.collectionViews.buttons["Only this device"].firstMatch.tap()
        let deviceOnly = app.buttons["Only this device"].firstMatch
        XCTAssertTrue(deviceOnly.waitForExistence(timeout: 5))
        deviceOnly.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        app.collectionViews.buttons["All your devices"].firstMatch.tap()
        XCTAssertTrue(app.buttons["All your devices"].firstMatch.waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Only this device"].exists)
    }

    @MainActor func testAppearanceDeviceOnly() throws {
        let app = launch("/settings/appearance", arguments: ["-device-only-settings", #""[\"app.map.mapStyle\"]""#])
        XCTAssertTrue(app.staticTexts["Map configuration"].waitForExistence(timeout: 10))
        app.swipeUp()
        XCTAssertTrue(app.buttons["Only this device"].waitForExistence(timeout: 5))
        try save("light-appearance-device-only")
    }

    /// Acceptance: choosing a result opens its page at the section, which flashes.
    @MainActor func testSearchOpensTheSection() throws {
        let app = launch("/settings")
        let field = app.searchFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        field.typeText("terrain")
        let result = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "3D terrain")).firstMatch
        XCTAssertTrue(result.waitForExistence(timeout: 5))
        result.tap()
        XCTAssertTrue(app.navigationBars["Appearance"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["3D terrain"].waitForExistence(timeout: 1))
        try save("check-search-landing", settle: 0)
    }
}
