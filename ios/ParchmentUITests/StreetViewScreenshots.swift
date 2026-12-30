import XCTest

/// Street view (16): PLACE_URL's peek opens it, then Swap, the credit's menu, stepping and Close, each saved to its
/// *_PATH; LAYER_PATH saves the coverage with the control after switching Street imagery on. SHADOWS sets the building
/// shadows, EXTRA_ARGS adds space-separated launch arguments, such as the test server's `-mapillary-graph`.
nonisolated final class StreetViewScreenshots: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func launch(_ extra: [String]) -> XCUIApplication {
        let app = XCUIApplication()
        let server: [String] = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview"]
        let extraArgs: [String] = env["EXTRA_ARGS"]?.split(separator: " ").map(String.init) ?? []
        let shadows: [String] = env["SHADOWS"].map { ["-map-shadows", $0] } ?? []
        app.launchArguments = server + extra + extraArgs + shadows
        app.launch()
        return app
    }

    @MainActor func testPeekToStreetView() throws {
        let app = launch(["-url", env["PLACE_URL"] ?? "/place/node/12277427942", "-sheet", "peek"])
        let peek = app.buttons["Street-level view near this place"].firstMatch
        XCTAssertTrue(peek.waitForExistence(timeout: 25))
        sleep(2)
        save("PEEK_PATH")
        peek.tap()
        sleep(UInt32(env["SETTLE"] ?? "8") ?? 8)
        save("VIEW_PATH")
        let swap = app.buttons["Swap views"].firstMatch
        swap.tap()
        sleep(2)
        save("SWAPPED_PATH")
        swap.tap()
        sleep(2)
        let credit = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Mapillary'")).firstMatch
        if credit.waitForExistence(timeout: 5) {
            credit.tap()
            sleep(1)
            save("ATTRIBUTION_PATH")
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
            sleep(1)
        }
        let forward = app.buttons["Step forward"].firstMatch
        for _ in 0..<(Int(env["STEPS"] ?? "0") ?? 0) where forward.isEnabled {
            forward.tap()
            sleep(3)
        }
        save("STEPPED_PATH")
        app.buttons["Close"].firstMatch.tap()
        sleep(3)
        save("AFTER_PATH")
    }

    @MainActor func testCoverageLayer() throws {
        let app = launch(["-camera", env["CAMERA"] ?? "35.2271,-80.8431,17", "-layers", "map", "-expand", "default:group:mapillary"])
        let toggle = app.switches["Street imagery"].firstMatch
        XCTAssertTrue(toggle.waitForExistence(timeout: 20))
        if toggle.value as? String != "1" { toggle.switches.firstMatch.tap() }
        app.buttons["Close"].firstMatch.tap()
        sleep(UInt32(env["SETTLE"] ?? "6") ?? 6)
        save("LAYER_PATH")
        guard let x = env["TAP_X"].flatMap(Double.init), let y = env["TAP_Y"].flatMap(Double.init) else { return }
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).tap()
        sleep(8)
        save("TAPPED_PATH")
    }

    /// DIRECTIONS' first trip in Route preview on step STEP: PREVIEW_PATH, then its photo opens street view (VIEW_PATH),
    /// and Close returns to the same step (AFTER_PATH).
    @MainActor func testRoutePreviewStep() throws {
        let app = launch(["-url", env["DIRECTIONS"] ?? "/directions?wp=35.2271,-80.8431,Uptown&wp=35.2258,-80.8528,Stadium&mode=walking",
                          "-expand", "preview,step:\(env["STEP"] ?? "1")"])
        let trip = app.buttons.matching(NSPredicate(format: "label CONTAINS 'min'")).firstMatch
        XCTAssertTrue(trip.waitForExistence(timeout: 25))
        trip.tap()
        sleep(6)
        save("PREVIEW_PATH")
        let photo = app.buttons["Street-level view at this step"].firstMatch
        XCTAssertTrue(photo.waitForExistence(timeout: 25))
        sleep(3)
        save("PREVIEW_PATH")
        photo.tap()
        sleep(UInt32(env["SETTLE"] ?? "8") ?? 8)
        save("VIEW_PATH")
        app.buttons["Close"].firstMatch.tap()
        XCTAssertTrue(photo.waitForExistence(timeout: 10))
        sleep(2)
        save("AFTER_PATH")
    }

    /// Opens street view from PLACE_URL's peek, then turns the device: PORTRAIT_PATH, LANDSCAPE_PATH, LANDSCAPE_SWAPPED_PATH,
    /// RESTORED_PATH back upright, and AFTER_PATH once Close, pressed on its side, has returned to the place.
    @MainActor func testRotation() throws {
        let app = launch(["-url", env["PLACE_URL"] ?? "/place/node/12277427942", "-sheet", "peek"])
        let peek = app.buttons["Street-level view near this place"].firstMatch
        XCTAssertTrue(peek.waitForExistence(timeout: 25))
        sleep(2)
        peek.tap()
        sleep(UInt32(env["SETTLE"] ?? "8") ?? 8)
        save("PORTRAIT_PATH")
        XCUIDevice.shared.orientation = .landscapeLeft
        sleep(3)
        save("LANDSCAPE_PATH")
        let swap = app.buttons["Swap views"].firstMatch
        XCTAssertTrue(swap.isHittable)
        swap.tap()
        sleep(2)
        save("LANDSCAPE_SWAPPED_PATH")
        swap.tap()
        sleep(2)
        XCUIDevice.shared.orientation = .portrait
        sleep(3)
        save("RESTORED_PATH")
        XCUIDevice.shared.orientation = .landscapeLeft
        sleep(2)
        let close = app.buttons["Close"].firstMatch
        XCTAssertTrue(close.isHittable)
        close.tap()
        sleep(3)
        save("AFTER_PATH")
        XCUIDevice.shared.orientation = .portrait
    }

    /// A deep link to STREET_URL from a map at CAMERA, turned to its side unless UPRIGHT is set: OPEN_PATH, then
    /// STEPPED_PATH after STEPS steps forward.
    @MainActor func testDeepLink() throws {
        if env["UPRIGHT"] == nil { XCUIDevice.shared.orientation = .landscapeLeft }
        let app = launch(["-url", env["STREET_URL"] ?? "/street/900000000000001", "-camera", env["CAMERA"] ?? "39.5,-95,3"])
        XCTAssertTrue(app.buttons["Swap views"].firstMatch.waitForExistence(timeout: 25))
        sleep(UInt32(env["SETTLE"] ?? "8") ?? 8)
        save("OPEN_PATH")
        let forward = app.buttons["Step forward"].firstMatch
        for _ in 0..<(Int(env["STEPS"] ?? "1") ?? 1) where forward.isEnabled {
            forward.tap()
            sleep(4)
        }
        save("STEPPED_PATH")
        XCUIDevice.shared.orientation = .portrait
    }

    private func save(_ key: String) {
        guard let path = env[key] else { return }
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: path))
    }
}
