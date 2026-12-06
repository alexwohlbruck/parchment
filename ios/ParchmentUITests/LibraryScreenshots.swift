import XCTest

/// The Library screenshots only taps reach (13b–13d · *Screenshots*). Point `SERVER` at the realtime fixture with
/// the library stand-in behind it, set `USER_JSON` to its user, `SCREENSHOT_DIR`, and `RECOVERY_WORDS` to restore.
nonisolated final class LibraryScreenshots: XCTestCase {
    @MainActor private func launch(_ arguments: [String] = [], appearance: String? = nil) -> XCUIApplication {
        let environment = ProcessInfo.processInfo.environment
        let server = environment["SERVER"] ?? "http://localhost:5065"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview"] + arguments
        if let user = environment["USER_JSON"] {
            app.launchArguments += ["-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        let screenshot = XCUIScreen.main.screenshot()
        if let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    /// Restores the fixture identity with its words, so private collections open on later launches.
    @MainActor func testRestoreFixtureIdentity() throws {
        let words = try XCTUnwrap(ProcessInfo.processInfo.environment["RECOVERY_WORDS"])
        let app = launch(["-route", "identity-restore"])
        let useWords = app.buttons["Use recovery words instead"]
        if useWords.waitForExistence(timeout: 15) { useWords.tap() }
        let field = app.textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText(words)
        app.buttons["Restore"].tap()
        sleep(3)
    }

    @MainActor func testCollectionMenu() throws {
        let app = launch(["-url", "/library/collections", "-sheet", "full"])
        let more = app.buttons["More"].firstMatch
        XCTAssertTrue(more.waitForExistence(timeout: 15))
        more.tap()
        try capture("light-collection-menu")
    }

    @MainActor func testCreatePrivate() throws {
        let app = launch(["-url", "/library/collections", "-sheet", "full"])
        let add = app.buttons["New collection"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let name = app.textFields["Enter collection name"]
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText("Rooftops\n")
        app.staticTexts["Private"].tap()
        app.swipeDown(velocity: .slow)
        try capture("light-collection-create")
    }

    /// Creates a private collection, so the stand-in's copy can be checked to hold only ciphertext.
    @MainActor func testCreatePrivateSaves() throws {
        let app = launch(["-url", "/library/collections", "-sheet", "full"])
        let add = app.buttons["New collection"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let name = app.textFields["Enter collection name"]
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText("Rooftops\n")
        app.staticTexts["Private"].tap()
        app.buttons["Create"].tap()
        XCTAssertTrue(app.staticTexts["Rooftops"].waitForExistence(timeout: 10))
    }
}
