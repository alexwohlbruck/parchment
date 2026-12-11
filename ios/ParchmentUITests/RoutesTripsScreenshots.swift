import XCTest

/// 13e's checks that need taps. Point `SERVER` at the realtime fixture with the library stand-in behind it and set
/// `USER_JSON` to its user; the stand-in's state shows what reached the server.
nonisolated final class RoutesTripsScreenshots: XCTestCase {
    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
        let environment = ProcessInfo.processInfo.environment
        let server = environment["SERVER"] ?? "http://localhost:5066"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview"] + arguments
        if let user = environment["USER_JSON"] {
            app.launchArguments += ["-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        app.launch()
        return app
    }

    @MainActor private func menu(_ app: XCUIApplication, row title: String) {
        let row = app.staticTexts[title]
        XCTAssertTrue(row.waitForExistence(timeout: 15))
        row.press(forDuration: 1)
    }

    @MainActor func testRenameTrip() throws {
        let app = launch(["-url", "/library/trips", "-sheet", "full"])
        menu(app, row: "Saturday market")
        app.buttons["Rename"].tap()
        let field = app.textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.clearAndType("Farmers market")
        app.alerts.buttons["Save"].tap()
        XCTAssertTrue(app.staticTexts["Farmers market"].waitForExistence(timeout: 10))
    }

    @MainActor func testDeleteTripAndUndo() throws {
        let app = launch(["-url", "/library/trips", "-sheet", "full"])
        menu(app, row: "Dinner with Sam")
        app.buttons["Delete"].tap()
        app.sheets.buttons["Delete"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Dinner with Sam"].waitForNonExistence(timeout: 10))
        sleep(1)
        // The banner lives in its own pass-through window, which the accessibility tree doesn't list: tap where Undo sits.
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: 306, dy: 797)).tap()
        XCTAssertTrue(app.staticTexts["Dinner with Sam"].waitForExistence(timeout: 10))
    }

    @MainActor func testArchiveAndDeleteRoute() throws {
        let app = launch(["-url", "/library/routes", "-sheet", "full"])
        menu(app, row: "To the airport")
        app.buttons["Archive"].tap()
        XCTAssertTrue(app.staticTexts["To the airport"].waitForNonExistence(timeout: 10))
        menu(app, row: "Little Sugar Creek walk")
        app.buttons["Delete"].tap()
        app.sheets.buttons["Delete"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Little Sugar Creek walk"].waitForNonExistence(timeout: 10))
    }
}

private extension XCUIElement {
    func clearAndType(_ text: String) {
        tap()
        if let value = value as? String, !value.isEmpty {
            typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: value.count))
        }
        typeText(text)
    }
}
