import XCTest

/// A live transit trip: advice in the list, the trip page's board landed on the planned run, and picking a later one.
nonisolated final class TransitTripScreenshots: XCTestCase {
    private func label(_ text: String) -> NSPredicate { NSPredicate(format: "label CONTAINS %@", text) }

    @MainActor func testAdviceBoardAndPick() throws {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
            "-url", env["DIRECTIONS"] ?? "/directions?wp=35.2271,-80.8431,Trade%20%26%20Tryon&wp=35.3074,-80.7334,UNC%20Charlotte&mode=transit",
            "-sheet", env["SHEET"] ?? "half",
        ]
        app.launch()
        let advised = app.buttons.containing(label(env["ADVICE"] ?? "Leave")).firstMatch
        XCTAssertTrue(advised.waitForExistence(timeout: 30))
        sleep(2)
        save("LIST_PATH")

        let ride = app.buttons.containing(label(env["ROW"] ?? "501")).firstMatch
        XCTAssertTrue(ride.waitForExistence(timeout: 5))
        ride.tap()
        if let target = env["STATION"] {
            let row = app.staticTexts.containing(label(target)).firstMatch
            XCTAssertTrue(row.waitForExistence(timeout: 20))
            for _ in 0..<8 where !(row.isHittable && row.frame.minY < app.frame.height * 0.5) { app.swipeUp(velocity: .slow) }
            sleep(2)
            save("STATION_PATH")
            return
        }
        let planned = app.buttons.containing(label("Planned departure")).firstMatch
        XCTAssertTrue(planned.waitForExistence(timeout: 30))
        for _ in 0..<4 where !(planned.isHittable && planned.frame.maxY < app.frame.height * 0.85) { app.swipeUp(velocity: .slow) }
        sleep(2)
        save("BOARD_PATH")
        if env["WAIT_SWITCH"] != nil {
            XCTAssertTrue(app.staticTexts.containing(label("Moved to the")).firstMatch.waitForExistence(timeout: 180))
            sleep(1)
            save("SWITCH_PATH")
            return
        }
        let disruption = app.buttons.containing(label("No service")).firstMatch
        if env["ALERT_PATH"] != nil, disruption.exists {
            disruption.tap()
            sleep(1)
            save("ALERT_PATH")
            disruption.tap()
        }

        let later = app.buttons.containing(label("Switch to")).firstMatch
        if later.exists && later.isHittable {
            later.tap()
            sleep(3)
            save("PICK_PATH")
        }
    }

    @MainActor private func save(_ key: String) {
        let screenshot = XCUIScreen.main.screenshot()
        if let path = ProcessInfo.processInfo.environment[key] { try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path)) }
        add(XCTAttachment(screenshot: screenshot))
    }
}
