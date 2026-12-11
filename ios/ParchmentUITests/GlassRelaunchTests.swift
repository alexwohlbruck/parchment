import XCTest

/// Launches that bring glass into view beside glass already on screen: the tilted map's compass with the weather chip,
/// and guidance cut short. SERVER is a server with weather and directions; DIRECTIONS as in `GuidanceTapTests`;
/// RELAUNCHES sets how many bare launches follow (default 10, since the crash was a race).
nonisolated final class GlassRelaunchTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }
    private var server: [String] { ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview"] }

    @MainActor func testRelaunchOnTiltedMap() throws {
        let app = XCUIApplication()
        app.launchArguments = server + ["-camera", "35.2271,-80.8431,14,30,55"]
        app.launch()
        sleep(8)
        XCTAssertEqual(app.state, .runningForeground)
        app.terminate()
        relaunch(app)
    }

    @MainActor func testRelaunchAfterGuidanceIsCutShort() throws {
        let app = XCUIApplication()
        app.launchArguments = server + ["-url", env["DIRECTIONS"] ?? "/directions?wp=35.2271,-80.8431,Uptown&wp=35.3071,-80.7352,UNC%20Charlotte&mode=driving",
                                        "-expand", "start", "-simulate", env["SIMULATE"] ?? "6"]
        app.launch()
        let trip = app.buttons.matching(NSPredicate(format: "label CONTAINS 'min' OR label CONTAINS 'hr'")).firstMatch
        XCTAssertTrue(trip.waitForExistence(timeout: 25))
        trip.tap()
        XCTAssertTrue(app.buttons["End navigation"].firstMatch.waitForExistence(timeout: 25))
        sleep(8)
        app.terminate()
        relaunch(app)
    }

    @MainActor private func relaunch(_ app: XCUIApplication) {
        for launch in 1...(Int(env["RELAUNCHES"] ?? "") ?? 10) {
            app.launchArguments = server
            app.launch()
            sleep(8)
            XCTAssertEqual(app.state, .runningForeground, "launch \(launch) didn't stay up")
            app.terminate()
        }
    }
}
