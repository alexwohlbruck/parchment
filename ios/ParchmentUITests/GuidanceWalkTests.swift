import XCTest

/// The phone still guides a walk on its own, now that the engine lives in ParchmentKit (31k): the app launches, a walking
/// route starts, and guidance replays along it. SERVER is the native test server, SHOTS where the screenshot goes.
nonisolated final class GuidanceWalkTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor func testAWalkIsGuidedOnThePhone() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:8790", "-session-token", "native-test-session",
                               "-url", "/directions?wp=35.2516592,-80.8079316,Home&wp=35.229578,-80.840986,Work&mode=walking",
                               "-expand", "start", "-simulate", "4"]
        app.launch()
        let trip = app.buttons.matching(NSPredicate(format: "label CONTAINS 'min'")).firstMatch
        XCTAssertTrue(trip.waitForExistence(timeout: 30))
        trip.tap()
        XCTAssertTrue(app.buttons["End navigation"].firstMatch.waitForExistence(timeout: 30), "guidance runs on the phone")
        sleep(20)
        XCTAssertEqual(app.state, .runningForeground)
        let shots = env["SHOTS"] ?? "/tmp/pm-31k-shots"
        try? FileManager.default.createDirectory(atPath: shots, withIntermediateDirectories: true)
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: shots).appendingPathComponent("31k-phone-guidance.png"))
    }
}
