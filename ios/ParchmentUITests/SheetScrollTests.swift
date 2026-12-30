import XCTest

/// Every phone content sheet grows to full before its content scrolls (02, `sheetDetents`). Needs a server (`SERVER`)
/// with the fixture seed (`FIXTURE_SEED`); `ROUTES` (comma-separated web paths) overrides the default set.
nonisolated final class SheetScrollTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    private var routes: [String] {
        env["ROUTES"].map { $0.split(separator: ",").map(String.init) } ?? [
            "/search?q=coffee", "/library/collections", "/library/routes", "/lookout", "/timeline",
            "/place/way/174231925", "/directions?wp=35.2516592,-80.8079316,Home&wp=35.229578,-80.840986,Discovery&mode=drive",
        ]
    }

    @MainActor func testSheetsGrowBeforeTheirContentScrolls() throws {
        try XCTSkipUnless(UIDevice.current.userInterfaceIdiom == .phone, "phone sheets; the iPad card has CardScrollTests")
        var failures: [String] = []
        for route in routes {
            let app = XCUIApplication()
            app.launchArguments = [
                "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "native-test-session",
                "-fixture-seed", env["FIXTURE_SEED"] ?? "", "-url", route, "-camera", "35.2271,-80.8431,14",
            ]
            app.launch()
            let close = app.buttons["Close"].firstMatch
            guard close.waitForExistence(timeout: 20) else { failures.append("\(route): no Close"); continue }
            sleep(4)
            let resting = close.frame.minY
            let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.88))
            start.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7)),
                        withVelocity: .slow, thenHoldForDuration: 0.2)
            sleep(2)
            let moved = resting - close.frame.minY
            if moved < 100 { failures.append("\(route): sheet moved \(Int(moved)) pt") }
            add(XCTAttachment(screenshot: XCUIScreen.main.screenshot()))
            app.terminate()
        }
        XCTAssertTrue(failures.isEmpty, "content scrolled before the sheet grew: \(failures.joined(separator: "; "))")
    }
}
