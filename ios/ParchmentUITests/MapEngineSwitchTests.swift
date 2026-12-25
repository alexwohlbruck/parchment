import XCTest

/// Chooses Ressel in the command palette, moves the map and goes back to MapLibre. Only for a project generated from
/// `ressel.yml`, with a server whose account has `map:ressel_engine`.
nonisolated final class MapEngineSwitchTests: XCTestCase {
    @MainActor func testThereAndBack() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "fixture", "-map-engine", "maplibre",
            "-camera", "38.904,-77.047,15.6,20,55",
        ]
        app.launch()
        XCTAssertTrue(app.buttons["Command palette"].waitForExistence(timeout: 20))
        sleep(8)
        try shot("1-maplibre")

        guard try choose("Ressel", in: app) else { throw XCTSkip("No other engine is offered") }
        try shot("2-choosing")
        sleep(12)
        try shot("3-ressel")

        let compass = app.buttons["Reset to north"]
        XCTAssertTrue(compass.isHittable)
        compass.tap()
        sleep(3)
        XCTAssertFalse(compass.exists && compass.isHittable)
        let middle = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
        middle.press(forDuration: 0.05, thenDragTo: middle.withOffset(CGVector(dx: -120, dy: 160)))
        sleep(4)
        try shot("4-moved")

        XCTAssertTrue(try choose("MapLibre GL", in: app))
        sleep(12)
        // Flat and north up, as Ressel left it, so there is no compass.
        XCTAssertFalse(compass.exists && compass.isHittable)
        try shot("5-back")
    }

    @MainActor private func choose(_ engine: String, in app: XCUIApplication) throws -> Bool {
        app.buttons["Command palette"].tap()
        let command = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Choose map engine'")).firstMatch
        sleep(1)
        let middle = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
        for _ in 0..<8 where !(command.exists && command.isHittable) {
            middle.press(forDuration: 0.05, thenDragTo: middle.withOffset(CGVector(dx: 0, dy: -200)))
            sleep(1)
        }
        try shot("palette-\(engine.prefix(6))")
        guard command.exists else { return false }
        command.tap()
        let option = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", engine)).firstMatch
        XCTAssertTrue(option.waitForExistence(timeout: 3))
        option.tap()
        return true
    }

    @MainActor private func shot(_ name: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        if let folder = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: folder).appending(path: "\(name).png"))
        }
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = name
        add(attachment)
    }
}
