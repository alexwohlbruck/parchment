import XCTest

/// Place pages, route choices, collections (31o) and offline maps (31l) with no phone, against the native test server.
/// Signs in by email, then follows the host's commands in `WATCH_CONTROL` (`WatchControl`), so the host can cut the
/// server and replay walks between steps.
nonisolated final class WatchDepthUITests: XCTestCase {
    private let server = ProcessInfo.processInfo.environment["WATCH_SERVER"] ?? "http://localhost:8790"
    private let shots = ProcessInfo.processInfo.environment["WATCH_SHOTS"] ?? "/tmp/pm-31lo-shots"
    private let folder = ProcessInfo.processInfo.environment["WATCH_CONTROL"] ?? "/tmp/pm-31lo-control"

    @MainActor func testDrive() {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server, "-watch-tile-manifest", "\(server)/tiles/raster/manifest", "-offline-any-network", "YES",
                               "-watch-typed-email", "magellan@parchment.test", "-watch-typed-code", "12345678"]
            + (ProcessInfo.processInfo.environment["WATCH_ALTITUDE"].map { ["-watch-altitude", $0] } ?? [])
        app.launch()
        let control = WatchControl(app: app, folder: folder, shots: shots)
        let useEmail = app.buttons["Use email"]
        if useEmail.waitForExistence(timeout: 8) {
            useEmail.tap()
            XCTAssertTrue(app.textFields["Code"].waitForExistence(timeout: 10))
        }
        XCTAssertTrue(app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Work'")).firstMatch.waitForExistence(timeout: 15))
        control.allowLocation()
        control.run(for: 60)
    }
}
