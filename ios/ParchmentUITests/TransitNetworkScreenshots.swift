import XCTest

/// The Transit layer's network on the map (15e/15f). CAMERA and MAP_TIME place it; TAP_X and TAP_Y place a tap as
/// fractions of the screen, since stations and bullets are map content only a screenshot finds.
nonisolated final class TransitNetworkScreenshots: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func launch(_ extra: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview",
                               "-camera", env["CAMERA"] ?? "40.7570,-73.9860,16"]
            + (env["MAP_TIME"].map { ["-map-time", $0] } ?? []) + extra
        app.launch()
        return app
    }

    /// Opens the layer selector with Transit's row expanded and switched on.
    @MainActor private func transitRow(_ app: XCUIApplication) -> XCUIElement {
        let toggle = app.switches["Transit"].firstMatch
        XCTAssertTrue(toggle.waitForExistence(timeout: 20))
        if toggle.value as? String != "1" { toggle.switches.firstMatch.tap() }
        return toggle
    }

    @MainActor private func closeLayers(_ app: XCUIApplication) {
        app.buttons["Close"].firstMatch.tap()
        sleep(UInt32(env["SETTLE"] ?? "10") ?? 10)
    }

    @MainActor func testNetwork() throws {
        let app = launch(["-layers", "map", "-expand", "default:group:transit"])
        _ = transitRow(app)
        if let chip = env["CLASS_OFF"] {
            let toggle = app.buttons[chip].firstMatch.exists ? app.buttons[chip].firstMatch : app.switches[chip].firstMatch
            XCTAssertTrue(toggle.waitForExistence(timeout: 5))
            toggle.tap()
        }
        if let appearance = env["APPEARANCE"] { app.buttons[appearance].firstMatch.tap() }
        save("LAYERS_PATH")
        closeLayers(app)
        save("MAP_PATH")
        guard let x = env["TAP_X"].flatMap(Double.init), let y = env["TAP_Y"].flatMap(Double.init) else { return }
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).tap()
        sleep(4)
        save("TAPPED_PATH")
    }

    /// A line page with Transit already on (LINE_URL), pinched in on its centre; then Close, for the network restored.
    @MainActor func testIsolatedLine() throws {
        let app = launch(["-url", env["LINE_URL"] ?? "/transit/route/886/501", "-sheet", "peek"])
        XCTAssertTrue(app.staticTexts["Stops"].waitForExistence(timeout: 25))
        sleep(4)
        let x = Double(env["TAP_X"] ?? "0.36") ?? 0.36, y = Double(env["TAP_Y"] ?? "0.3") ?? 0.3
        for _ in 0..<(Int(env["ZOOMS"] ?? "3") ?? 3) {
            app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)).doubleTap()
            sleep(1)
        }
        sleep(UInt32(env["SETTLE"] ?? "10") ?? 10)
        save("MAP_PATH")
        app.buttons["Close"].firstMatch.tap()
        sleep(8)
        save("AFTER_PATH")
    }

    /// Drags the map east PANS times at z11, settling between, so the log shows the mounts along the way.
    @MainActor func testPan() throws {
        let app = launch(["-layers", "map", "-expand", "default:group:transit"])
        _ = transitRow(app)
        closeLayers(app)
        let pans = Int(env["PANS"] ?? "6") ?? 6
        for _ in 0..<pans {
            let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.4))
            from.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.45)))
            sleep(3)
        }
        sleep(5)
        save("MAP_PATH")
    }

    /// What VoiceOver reads on the Transit row and its filters, and the system's audit of that sheet.
    @MainActor func testTransitRowAccessibility() throws {
        let app = launch(["-layers", "map", "-expand", "default:group:transit"])
        _ = transitRow(app)
        sleep(2)
        let sheet = app.descendants(matching: .any).matching(NSPredicate(format: "label IN %@", ["Transit", "Live", "Full service", "Rail", "Bus", "Ferry", "Other"]))
        var lines: [String] = []
        for i in 0..<sheet.count {
            let e = sheet.element(boundBy: i)
            lines.append("\(e.elementType.rawValue) '\(e.label)' value=\(String(describing: e.value)) selected=\(e.isSelected) h=\(Int(e.frame.height))")
        }
        let report = lines.joined(separator: "\n")
        if let path = env["A11Y_PATH"] { try? report.write(toFile: path, atomically: true, encoding: .utf8) }
        save("LAYERS_PATH")
        try app.performAccessibilityAudit(for: [.dynamicType, .elementDetection, .hitRegion, .sufficientElementDescription, .trait]) { issue in
            let text = "\(issue.auditType) \(issue.element?.label ?? "-"): \(issue.compactDescription)"
            if let path = self.env["AUDIT_PATH"], let handle = FileHandle(forWritingAtPath: path) ?? {
                FileManager.default.createFile(atPath: path, contents: nil); return FileHandle(forWritingAtPath: path) }() {
                handle.seekToEndOfFile(); handle.write((text + "\n").data(using: .utf8)!); handle.closeFile()
            }
            return false
        }
    }

    @MainActor private func save(_ key: String) {
        let screenshot = XCUIScreen.main.screenshot()
        if let path = env[key] { try? screenshot.pngRepresentation.write(to: URL(fileURLWithPath: path)) }
        add(XCTAttachment(screenshot: screenshot))
    }
}
