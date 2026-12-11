import XCTest

/// Taps in the guidance sheet land during a moving simulated drive: DIRECTIONS plans the trip, SIMULATE sets the replay
/// speed (default 2) and SHADOWS the building shadows.
nonisolated final class GuidanceTapTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor func testSheetTapsWhileDriving() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview",
                               "-url", env["DIRECTIONS"] ?? "/directions?wp=35.2271,-80.8431,Uptown&wp=35.2258,-80.8528,Stadium&mode=driving",
                               "-expand", "start", "-simulate", env["SIMULATE"] ?? "2"] + (env["SHADOWS"].map { ["-map-shadows", $0] } ?? [])
        app.launch()
        let trip = app.buttons.matching(NSPredicate(format: "label CONTAINS 'min'")).firstMatch
        XCTAssertTrue(trip.waitForExistence(timeout: 25))
        trip.tap()
        let end = app.buttons["End navigation"].firstMatch
        XCTAssertTrue(end.waitForExistence(timeout: 25))
        sleep(6)

        let grabber = app.buttons["Sheet Grabber"].firstMatch
        XCTAssertTrue(grabber.waitForExistence(timeout: 5))
        for _ in 0..<6 {
            let before = grabber.value as? String
            let start = Date()
            grabber.tap()
            let changed = NSPredicate { _, _ in grabber.value as? String != before }
            XCTAssertEqual(XCTWaiter.wait(for: [expectation(for: changed, evaluatedWith: nil)], timeout: 3), .completed, "the sheet didn't move")
            XCTAssertLessThan(Date().timeIntervalSince(start), 3)
            sleep(1)
        }
        XCTAssertTrue(end.isHittable)
    }
}
