import XCTest

/// Directions states that need typing or taps (14 · *Screenshots*). They need the directions proxy (`SERVER`) and
/// `SCREENSHOT_DIR`.
nonisolated final class DirectionsScreenshots: XCTestCase {
    private static let link = "/directions?wp=35.2271,-80.8431,Trade%20%26%20Tryon&wp=35.1531,-80.8296,SouthPark"

    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview", "-camera", "35.2271,-80.8431,14",
        ] + arguments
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

    /// Check 4: typing in To lists suggestions near the map's centre, and picking one names the stop and plans.
    @MainActor func testSuggestions() throws {
        let app = launch(["-url", "/directions", "-sheet", "full"])
        let to = app.textFields["To"]
        XCTAssertTrue(to.waitForExistence(timeout: 15))
        to.tap()
        to.typeText("bank of")
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'Bank of America'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 10))
        try save("light-directions-suggestions")
        row.tap()
        XCTAssertTrue(app.textFields["To"].waitForExistence(timeout: 5))
    }

    /// Check 9: the time sheet on Arrive by tomorrow, and the toolbar reading it back.
    @MainActor func testTimeSheet() throws {
        let app = launch(["-url", Self.link])
        let now = app.buttons["Now"].firstMatch
        XCTAssertTrue(now.waitForExistence(timeout: 15))
        now.tap()
        let arrive = app.buttons["Arrive by"].firstMatch
        XCTAssertTrue(arrive.waitForExistence(timeout: 5))
        arrive.tap()
        app.buttons["Tomorrow"].firstMatch.tap()
        try save("light-directions-time-sheet")
        app.buttons["Done"].firstMatch.tap()
        let label = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Arrive by'")).firstMatch
        XCTAssertTrue(label.waitForExistence(timeout: 5))
        try save("light-directions-arrive-by")
    }

    /// Check 3: swapping the stops reverses them and plans again.
    @MainActor func testSwap() throws {
        let app = launch(["-url", Self.link])
        let swap = app.buttons["Swap"].firstMatch
        XCTAssertTrue(swap.waitForExistence(timeout: 15))
        sleep(3)
        swap.tap()
        sleep(1)
        let from = app.textFields["From"]
        XCTAssertEqual(from.value as? String, "SouthPark")
    }

    /// Checks 5, 13 and 14: a tap on a POI fills the empty stop with its name; a trip opens and comes back to the same
    /// list; closing Directions takes the line off the map.
    @MainActor func testMapTapTripAndClose() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview", "-camera", "35.226004,-80.845956,18.5",
            "-url", "/directions?wp=35.2271,-80.8431,Trade%20%26%20Tryon", "-sheet", "peek",
        ]
        app.launch()
        XCTAssertTrue(app.textFields["To"].waitForExistence(timeout: 15))
        sleep(8)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        let to = app.textFields["To"]
        let named = NSPredicate(format: "value == 'Waterbean Coffee'")
        expectation(for: named, evaluatedWith: to)
        waitForExpectations(timeout: 10)
        try save("light-directions-map-tap")

        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.81))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.3)))
        sleep(3)
        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'km' OR label CONTAINS 'mi'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 15))
        row.tap()
        sleep(2)
        try save("light-directions-trip-placeholder")
        let back = app.navigationBars.buttons.element(boundBy: 0)
        XCTAssertTrue(back.waitForExistence(timeout: 5))
        back.tap()
        XCTAssertEqual(to.waitForExistence(timeout: 5) ? to.value as? String : nil, "Waterbean Coffee")
        sleep(1)
        try save("light-directions-back")
        app.buttons["Close"].firstMatch.tap()
        sleep(2)
        try save("light-directions-closed")
    }
}
