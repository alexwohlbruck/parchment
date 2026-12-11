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

/// 13c's screenshots that need taps.
nonisolated final class SavingScreenshots: XCTestCase {
    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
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

    @MainActor func testPlaceSavedIn() throws {
        let app = launch(["-url", "/place/node/12277427942", "-sheet", "full", "-camera", "35.226,-80.846,15"])
        let savedIn = app.staticTexts["Saved in"]
        XCTAssertTrue(app.buttons["Manage collections"].waitForExistence(timeout: 15))
        for _ in 0..<6 where !savedIn.isHittable { app.swipeUp(velocity: .slow) }
        try capture("light-place-saved-in")
    }

    @MainActor func testPicker() throws {
        let app = launch(["-url", "/place/node/11093041435", "-sheet", "full", "-camera", "35.224,-80.845,15"])
        let save = app.buttons["Manage collections"]
        XCTAssertTrue(save.waitForExistence(timeout: 15))
        save.tap()
        XCTAssertTrue(app.navigationBars["Add to collection"].waitForExistence(timeout: 5))
        try capture(ProcessInfo.processInfo.environment["PICKER_NAME"] ?? "light-place-picker")
    }

    @MainActor func testSetFrequent() throws {
        let app = launch(["-url", "/library/collections", "-sheet", "full"])
        let home = app.staticTexts["Home"].firstMatch
        XCTAssertTrue(home.waitForExistence(timeout: 15))
        home.swipeLeft()
        app.buttons["Add frequent"].firstMatch.tap()
        let homes = app.buttons.matching(NSPredicate(format: "label == 'Home'"))
        XCTAssertTrue(homes.element(boundBy: 0).waitForExistence(timeout: 5))
        homes.element(boundBy: homes.count - 1).tap()
        let field = app.searchFields["Search for a place"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.typeText("co")
        XCTAssertTrue(app.staticTexts["Waterbean Coffee"].waitForExistence(timeout: 10))
        try capture("light-set-frequent")
    }

    @MainActor func testBookmarkEdit() throws {
        let app = launch(["-url", "/library/collections/col-food-0000000000000001", "-sheet", "full"])
        let row = app.staticTexts["Lilia"]
        XCTAssertTrue(row.waitForExistence(timeout: 15))
        row.press(forDuration: 1)
        app.buttons["Edit"].firstMatch.tap()
        XCTAssertTrue(app.navigationBars["Edit bookmark"].waitForExistence(timeout: 5))
        try capture("light-bookmark-edit")
    }

    /// Files a saved place into a second collection and out again, and saves a new place into a private collection.
    @MainActor func testToggleCollections() throws {
        let app = launch(["-url", "/place/node/12277427942", "-sheet", "full", "-camera", "35.226,-80.846,15"])
        let save = app.buttons["Manage collections"]
        XCTAssertTrue(save.waitForExistence(timeout: 15))
        save.tap()
        let parks = app.buttons.containing(NSPredicate(format: "label CONTAINS 'Parks'")).firstMatch
        XCTAssertTrue(parks.waitForExistence(timeout: 5))
        parks.tap()
        sleep(2)
        let dateNight = app.buttons.containing(NSPredicate(format: "label CONTAINS 'Date night'")).firstMatch
        dateNight.tap()
        sleep(3)
    }

    /// The dashboard's Recents card: swipe to remove, the context menu, then opening a recent (it zooms from its glyph).
    @MainActor func testDashboardRecents() throws {
        let appearance = ProcessInfo.processInfo.environment["APPEARANCE"] ?? "light"
        let app = launch(["-sheet", "full"])
        let row = app.buttons.containing(NSPredicate(format: "label CONTAINS 'Cafe Mogador'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 15))
        row.press(forDuration: 1.2)
        try capture("\(appearance)-dashboard-recents-menu")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.3)).tap()
        sleep(1)
        row.swipeLeft()
        try capture("\(appearance)-dashboard-recents-swipe")
        app.staticTexts["Navigation"].tap()
        sleep(1)
        row.tap()
        sleep(3)
        try capture("\(appearance)-dashboard-recent-opened")
    }
}
