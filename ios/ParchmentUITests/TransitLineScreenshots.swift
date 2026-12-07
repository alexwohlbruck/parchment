import XCTest

/// The line page reached the ways a rider gets there: a station's line bullet, a transfer bullet on the line, Back, and
/// a run on the station's board.
nonisolated final class TransitLineScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String, sheet: String = "half") -> XCUIApplication {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-url", url,
            "-sheet", sheet,
        ]
        app.launch()
        return app
    }

    private func label(_ text: String) -> NSPredicate { NSPredicate(format: "label CONTAINS %@", text) }

    @MainActor func testOpenFromStationThenTransferAndBack() throws {
        let app = launch("/place/way/1186330002?complex=1")
        let blue = app.buttons.containing(label("Lynx Blue Line")).firstMatch
        XCTAssertTrue(blue.waitForExistence(timeout: 20))
        blue.tap()
        XCTAssertTrue(app.staticTexts["Stops"].waitForExistence(timeout: 15))
        sleep(2)
        save("LINE_PATH")

        let gold = app.buttons.containing(label("CityLYNX Gold Line")).firstMatch
        for _ in 0..<12 where !(gold.exists && gold.isHittable && gold.frame.maxY < app.frame.height * 0.75) { app.swipeUp() }
        XCTAssertTrue(gold.isHittable)
        gold.tap()
        XCTAssertTrue(app.staticTexts["CityLYNX Gold Line"].waitForExistence(timeout: 15))
        sleep(2)
        save("TRANSFER_PATH")

        app.buttons["Back"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Light Rail - Lynx Blue Line"].waitForExistence(timeout: 10))
        sleep(2)
        save("BACK_PATH")
    }

    @MainActor func testFollowARunFromTheBoard() throws {
        let app = launch("/place/way/1186330002?complex=1&tab=transit", sheet: "full")
        let run = app.buttons.containing(label("South to I-485")).firstMatch
        XCTAssertTrue(app.buttons["Departures"].firstMatch.waitForExistence(timeout: 20))
        for _ in 0..<10 where !(run.exists && run.isHittable) { app.swipeUp() }
        run.tap()
        XCTAssertTrue(app.buttons["Stop following"].waitForExistence(timeout: 15))
        sleep(2)
        save("FOLLOW_PATH")
        app.buttons["Stop following"].tap()
        XCTAssertTrue(app.buttons["Stop following"].waitForNonExistence(timeout: 5))
    }

    /// A station's children name each line once, however many tracks OSM maps for it.
    @MainActor func testStationChildrenOneRowPerLine() throws {
        let app = launch("/place/way/1186330002?complex=1", sheet: "full")
        let inside = app.staticTexts["Inside CTC/Arena"]
        XCTAssertTrue(app.buttons["Departures"].firstMatch.waitForExistence(timeout: 20))
        for _ in 0..<10 where !(inside.exists && inside.isHittable) { app.swipeUp(velocity: .slow) }
        XCTAssertEqual(app.staticTexts.matching(identifier: "LYNX Blue Line").count, 1)
        sleep(1)
        save("INSIDE_PATH")
    }

    /// A vehicle badge sits where only a screenshot finds it, so TAP_X and TAP_Y place the tap as fractions of the screen.
    @MainActor func testTapAVehicleOnTheMap() throws {
        let env = ProcessInfo.processInfo.environment
        let app = launch(env["LINE_URL"] ?? "/transit/route/886/501")
        XCTAssertTrue(app.staticTexts["Stops"].waitForExistence(timeout: 20))
        sleep(UInt32(env["SETTLE"] ?? "8") ?? 8)
        save("BEFORE_PATH")
        let x = Double(env["TAP_X"] ?? "0.5") ?? 0.5, y = Double(env["TAP_Y"] ?? "0.25") ?? 0.25
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).tap()
        sleep(2)
        save("TAPPED_PATH")
    }

    @MainActor private func save(_ key: String) {
        let screenshot = XCUIScreen.main.screenshot()
        if let path = ProcessInfo.processInfo.environment[key] {
            try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path))
        }
        add(XCTAttachment(screenshot: screenshot))
    }
}

/// A line that fails to load offers Try again, which loads it once the server answers (the proxy fails for 25 s).
nonisolated final class TransitLineRetryScreenshots: XCTestCase {
    @MainActor func testTryAgain() throws {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview",
                               "-url", "/transit/route/886/22"]
        app.launch()
        let retry = app.buttons["Try again"]
        XCTAssertTrue(retry.waitForExistence(timeout: 15))
        let screenshot = XCUIScreen.main.screenshot()
        if let path = env["ERROR_PATH"] { try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path)) }
        sleep(25)
        retry.tap()
        XCTAssertTrue(app.staticTexts["Stops"].waitForExistence(timeout: 15))
    }
}
