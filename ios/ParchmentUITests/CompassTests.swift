import XCTest

/// The compass faces north and flattens on tap, then hides; a drag turns the map.
nonisolated final class CompassTests: XCTestCase {
    @MainActor func testTapFacesNorthAndHides() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8792",
            "-session-token", "fixture",
            "-camera", "35.2271,-80.8431,16,200,50",
        ]
        app.launch()

        let compass = app.buttons["Reset to north"]
        XCTAssertTrue(compass.waitForExistence(timeout: 15))
        let dial = compass.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        dial.press(forDuration: 0.05, thenDragTo: dial.withOffset(CGVector(dx: -60, dy: 40)))
        sleep(1)
        XCTAssertTrue(compass.isHittable)
        compass.tap()
        sleep(3)
        XCTAssertFalse(compass.exists && compass.isHittable)
    }
}
