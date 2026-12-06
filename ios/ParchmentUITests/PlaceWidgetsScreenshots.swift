import XCTest

/// The place widgets phase (10b) states that need scrolling or taps. They need the place proxy (`SERVER`) and the
/// fixture places in `10b-place-widgets.md`.
nonisolated final class PlaceWidgetsScreenshots: XCTestCase {
    private static let mall = "/place/way/184145758"

    @MainActor private func launch(_ path: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview", "-url", path,
        ]
        app.launch()
        return app
    }

    @MainActor private func save(_ name: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        if let dir = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    /// Drags the sheet's content up by `fraction` of the screen.
    @MainActor private func scroll(_ app: XCUIApplication, from: CGFloat = 0.85, by fraction: CGFloat) {
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: from))
        start.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: from - fraction)))
        sleep(2)
    }

    /// Checks 1 and 2: the mall's tab bar and related preview, the pinned bar, the tab, paging, and back.
    @MainActor func testMallTabs() throws {
        let app = launch(Self.mall)
        let header = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Inside Carolina Place Mall'")).firstMatch
        XCTAssertTrue(app.buttons["Overview"].waitForExistence(timeout: 20))
        scroll(app, by: 0.4)
        scroll(app, by: 0.25)
        XCTAssertTrue(header.waitForExistence(timeout: 10))
        try save(ProcessInfo.processInfo.environment["TABS_NAME"] ?? "light-place-tabs")
        scroll(app, by: 0.3)
        try save("light-place-tab-pinned")

        app.buttons.matching(NSPredicate(format: "label == 'Inside Carolina Place Mall'")).firstMatch.tap()
        sleep(2)
        for _ in 0..<4 { scroll(app, by: 0.5) }
        try save("light-place-tab-related")

        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Clothing Store'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        row.tap()
        XCTAssertTrue(app.buttons["Back"].waitForExistence(timeout: 15))
        sleep(3)
        try save("light-place-related-opened")
        app.buttons["Back"].tap()
        sleep(4)
        XCTAssertTrue(app.buttons["Inside Carolina Place Mall"].waitForExistence(timeout: 15))
        XCTAssertTrue(app.buttons["Inside Carolina Place Mall"].isSelected)
        try save("light-place-related-back")
    }

    /// Check 3: a deep link opens on the tab once it loads.
    @MainActor func testDeepLink() throws {
        let app = launch("\(Self.mall)?tab=related:children")
        XCTAssertTrue(app.buttons["Inside Carolina Place Mall"].waitForExistence(timeout: 20))
        sleep(2)
        XCTAssertTrue(app.buttons["Inside Carolina Place Mall"].isSelected)
        try save("light-place-deep-link")
    }

    @MainActor func testOsmDetails() throws {
        let app = launch(ProcessInfo.processInfo.environment["RACK"] ?? "/place/node/836057242")
        let capacity = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Capacity'")).firstMatch
        XCTAssertTrue(capacity.waitForExistence(timeout: 20))
        scroll(app, by: 0.3)
        try save("light-place-osm-details")
        capacity.tap()
        sleep(1)
        try save("light-place-osm-copied")
    }

    @MainActor func testBikeshare() throws {
        let app = launch(ProcessInfo.processInfo.environment["DOCK"] ?? "/place/node/13241314012")
        XCTAssertTrue(app.staticTexts["Docks"].waitForExistence(timeout: 20))
        scroll(app, by: 0.25)
        try save("light-place-bikeshare")
    }

    @MainActor func testNearby() throws {
        let app = launch(ProcessInfo.processInfo.environment["PARK"] ?? "/place/way/1004216938")
        XCTAssertTrue(app.buttons["Overview"].waitForExistence(timeout: 20))
        sleep(3)
        for _ in 0..<3 { scroll(app, by: 0.5) }
        try save("light-place-nearby")
    }

    /// Check 9: pan the pin off the right edge, then the hint frames the place again.
    @MainActor func testOffscreenHint() throws {
        let app = launch(ProcessInfo.processInfo.environment["CAFE"] ?? "/place/node/12277427942")
        XCTAssertTrue(app.buttons["Directions"].waitForExistence(timeout: 20))
        sleep(4)
        let map = app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.25))
        map.press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.25)))
        map.press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.25)))
        sleep(2)
        let hint = app.buttons["Return to place"]
        XCTAssertTrue(hint.waitForExistence(timeout: 5))
        try save("light-place-offscreen-hint")
        hint.tap()
        sleep(3)
        XCTAssertFalse(app.buttons["Return to place"].exists)
        try save("light-place-offscreen-returned")
    }
}
