import XCTest

/// The map's long press and its Dropped Pin card (10d · *Screenshots*), with a real press on the map.
nonisolated final class DroppedPinScreenshots: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func launch(_ extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview",
                               "-camera", env["CAMERA"] ?? "35.2271,-80.8431,16"] + extra
        app.launch()
        return app
    }

    @MainActor private func longPress(_ app: XCUIApplication, x: Double = 0.5, y: Double = 0.4) {
        sleep(UInt32(env["SETTLE"] ?? "6") ?? 6)
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).press(forDuration: 0.7)
    }

    /// The card at its peek once the address is in, then each submenu open.
    @MainActor func testCard() throws {
        let app = launch()
        longPress(app)
        let copy = app.buttons["Copy location"].firstMatch
        XCTAssertTrue(copy.waitForExistence(timeout: 10))
        sleep(3)
        save("CARD_PATH")
        copy.tap()
        sleep(1)
        save("COPY_PATH")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.1)).tap()
        sleep(1)
        app.buttons["View in"].firstMatch.tap()
        sleep(1)
        save("VIEWIN_PATH")
    }

    /// A tap on the map closes the card and takes the pin, opening nothing; a second press elsewhere moves it.
    @MainActor func testDismissAndReplace() throws {
        let app = launch()
        longPress(app)
        XCTAssertTrue(app.buttons["Copy location"].firstMatch.waitForExistence(timeout: 10))
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.2)).tap()
        XCTAssertTrue(app.buttons["Copy location"].firstMatch.waitForNonExistence(timeout: 5))
        save("DISMISSED_PATH")
        longPress(app, x: 0.7, y: 0.3)
        XCTAssertTrue(app.buttons["Copy location"].firstMatch.waitForExistence(timeout: 10))
        sleep(3)
        save("REPLACED_PATH")
    }

    /// Directions here fills To with the spot and From with Current location; the title opens the place.
    @MainActor func testActions() throws {
        let app = launch()
        longPress(app)
        let directions = app.buttons["Directions here"].firstMatch
        XCTAssertTrue(directions.waitForExistence(timeout: 10))
        sleep(3)
        directions.tap()
        sleep(4)
        save("DIRECTIONS_PATH")
        app.terminate()
        let again = launch()
        longPress(again)
        XCTAssertTrue(again.buttons["Copy location"].firstMatch.waitForExistence(timeout: 10))
        sleep(3)
        again.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@", env["TITLE"] ?? "Stoke")).firstMatch.tap()
        sleep(4)
        save("PLACE_PATH")
    }

    /// With two stops filled the card offers Add stop, which adds a third.
    @MainActor func testMultistop() throws {
        let app = launch(["-url", env["DIRECTIONS"] ?? "/directions?wp=35.2271,-80.8431,Trade%20%26%20Tryon&wp=35.1531,-80.8296,SouthPark", "-sheet", "peek"])
        longPress(app, y: 0.3)
        let add = app.buttons["Add stop"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 10))
        sleep(2)
        save("CARD_PATH")
        add.tap()
        sleep(3)
        save("ADDED_PATH")
    }

    @MainActor private func save(_ key: String) {
        let screenshot = XCUIScreen.main.screenshot()
        if let path = env[key] { try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path)) }
        add(XCTAttachment(screenshot: screenshot))
    }
}
