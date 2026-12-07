import XCTest

/// A station's Departures tab with alerts: one disruption opened, then the day's later runs loaded.
nonisolated final class StopDeparturesScreenshots: XCTestCase {
    @MainActor func testAlertsAndLaterDepartures() throws {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-url", env["PLACE"] ?? "/place/way/1186330002?complex=1&tab=transit",
            "-sheet", "full",
        ]
        app.launch()

        let disruption = app.buttons.containing(NSPredicate(format: "label CONTAINS 'No service'")).firstMatch
        XCTAssertTrue(disruption.waitForExistence(timeout: 15))
        disruption.tap()
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'Shuttle buses'")).firstMatch.waitForExistence(timeout: 5))
        let scheduled = app.buttons.containing(NSPredicate(format: "label CONTAINS 'scheduled change'")).firstMatch
        XCTAssertTrue(scheduled.exists)
        sleep(1)
        save("ALERTS_PATH")

        app.swipeUp()
        let later = app.buttons["Show later departures"]
        XCTAssertTrue(later.waitForExistence(timeout: 5))
        later.tap()
        XCTAssertTrue(later.waitForNonExistence(timeout: 15))
        sleep(1)
        save("LATER_PATH")
    }

    @MainActor func testOverviewCard() throws {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-url", env["PLACE"] ?? "/place/way/1186330002?complex=1",
            "-sheet", "full",
        ]
        app.launch()
        let card = app.buttons["Departures"].firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 15))
        for _ in 0..<3 where !app.staticTexts["Operated by CATS"].exists && !app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH 'Transit information'")).firstMatch.isHittable {
            app.swipeUp()
        }
        sleep(1)
        save("OVERVIEW_PATH")
    }

    @MainActor private func save(_ key: String) {
        let screenshot = XCUIScreen.main.screenshot()
        if let path = ProcessInfo.processInfo.environment[key] {
            try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path))
        }
        add(XCTAttachment(screenshot: screenshot))
    }
}
