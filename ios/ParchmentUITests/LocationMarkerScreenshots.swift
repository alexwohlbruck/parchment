import XCTest

/// The location dot and guidance's arrow (`UserLocationMarker.vue`). HEADING stands in for the simulator's missing
/// compass; DIRECTIONS and SIMULATE start guidance on a planned trip.
nonisolated final class LocationMarkerScreenshots: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func launch(_ extra: [String]) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview"]
            + (env["HEADING"].map { ["-heading", $0] } ?? []) + extra
        app.launch()
        return app
    }

    @MainActor func testDot() throws {
        let app = launch(["-camera", env["CAMERA"] ?? "40.7580,-73.9855,17"])
        let locate = app.buttons["Show my location"].firstMatch
        XCTAssertTrue(locate.waitForExistence(timeout: 20))
        locate.tap()
        sleep(1)
        save("PULSE_PATH")
        sleep(8)
        save("MAP_PATH")
    }

    /// Opens the first trip, which starts guiding unless EXPAND says otherwise; MAP_PATH after SETTLE, LATER_PATH after LATER more seconds.
    @MainActor func testGuidance() throws {
        let app = launch(["-url", env["DIRECTIONS"] ?? "", "-expand", env["EXPAND"] ?? "start"] + (env["SIMULATE"].map { ["-simulate", $0] } ?? []))
        let trip = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", env["TRIP_MATCH"] ?? "min")).firstMatch
        XCTAssertTrue(trip.waitForExistence(timeout: 25))
        trip.tap()
        sleep(UInt32(env["SETTLE"] ?? "12") ?? 12)
        save("MAP_PATH")
        guard let later = env["LATER"].flatMap(UInt32.init) else { return }
        sleep(later)
        save("LATER_PATH")
    }

    @MainActor private func save(_ key: String) {
        let screenshot = XCUIScreen.main.screenshot()
        if let path = env[key] { try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path)) }
        add(XCTAttachment(screenshot: screenshot))
    }
}
