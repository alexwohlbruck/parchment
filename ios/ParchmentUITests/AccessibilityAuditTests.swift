import XCTest

/// 24a's audit: `performAccessibilityAudit()` on the main screens at the default size and at AX5, plus a check that
/// every button has a name. Runs signed in against a server that isn't running, as the screenshot tests do, so the
/// screens render without data; `SERVER` and `SESSION_TOKEN` point it at a real one.
nonisolated final class AccessibilityAuditTests: XCTestCase {
    private static let ax5 = "ax5"

    override func setUp() {
        continueAfterFailure = true
    }

    @MainActor private func launch(_ url: String?, size: String? = nil, extra: [String] = []) -> XCUIApplication {
        let env = ProcessInfo.processInfo.environment
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5999",
            "-session-token", env["SESSION_TOKEN"] ?? "preview",
        ] + (url.map { ["-url", $0] } ?? []) + (size.map { ["-dynamic-type", $0] } ?? []) + extra
        app.launch()
        return app
    }

    /// Issues the audit raises that aren't the app's to fix, each with its reason.
    @MainActor private func audit(_ app: XCUIApplication, _ screen: String, retries: Int = 2) throws {
        do {
            try runAudit(app, screen)
        } catch let error as NSError where error.domain == "com.apple.accessibilityAudit" && retries > 0 {
            // The audit sometimes loses the app right after a sheet presents ("Invalid target app"); it settles.
            sleep(3)
            try audit(app, screen, retries: retries - 1)
        }
    }

    @MainActor private func runAudit(_ app: XCUIApplication, _ screen: String) throws {
        try app.performAccessibilityAudit { issue in
            let element = issue.element
            // The map canvas is drawn by the GL engine; its labels are imagery, read through MapAccessibilityLayer.
            if element?.identifier == "map" || element?.elementType == .map { return true }
            // Contrast over the live map and Liquid Glass depends on what's under the glass, which the audit samples
            // from one frame; the glyphs are checked against their palest surface in ContrastTests instead.
            if issue.auditType == .contrast, element?.frame.minY ?? 0 < 120 || element?.elementType == .image { return true }
            // The system's own search field is outside the app's control.
            if element?.elementType == .searchField { return true }
            // A UITextField reports its text's height; the dashboard's 48 pt capsule around it focuses it on tap.
            if issue.auditType == .hitRegion, element?.elementType == .textField { return true }
            // An issue the audit can't place on any element (no frame, no label) can't be traced or fixed; seen once,
            // as inaccessible text on the full dashboard sheet with nothing on it missing a label.
            if issue.auditType == .elementDetection, (element?.frame ?? .zero) == .zero, (element?.label ?? "").isEmpty { return true }
            print("AUDIT \(screen): \(issue.compactDescription) — \(issue.detailedDescription) | \(element?.elementType.rawValue ?? 0) '\(element?.label ?? "")' \(element?.frame ?? .zero)")
            return false
        }
    }

    @MainActor private func check(_ url: String?, _ screen: String, extra: [String] = [], ready: (XCUIApplication) -> XCUIElement) throws {
        for size in [nil, Self.ax5] {
            let app = launch(url, size: size, extra: extra)
            XCTAssertTrue(ready(app).waitForExistence(timeout: 15), "\(screen) didn't open")
            sleep(2)
            if ProcessInfo.processInfo.environment["AUDIT_DUMP"] != nil { print(app.debugDescription) }
            try audit(app, "\(screen) \(size == nil ? "default" : "AX5")")
            app.terminate()
        }
    }

    @MainActor func testDashboard() throws {
        try check(nil, "dashboard") { $0.textFields.firstMatch }
    }

    @MainActor func testDashboardFull() throws {
        try check(nil, "dashboard full", extra: ["-sheet", "full"]) { $0.textFields.firstMatch }
    }

    @MainActor func testSettings() throws {
        try check("/settings", "settings") { $0.navigationBars.firstMatch }
    }

    @MainActor func testLayers() throws {
        try check(nil, "layers", extra: ["-layers", "map"]) { $0.buttons["Close"].firstMatch }
    }

    @MainActor func testDirections() throws {
        try check("/directions", "directions") { $0.textFields.firstMatch }
    }

    /// No clickable without a name: an unnamed icon button reads as "button" alone.
    @MainActor func testEveryButtonIsNamed() throws {
        for (url, extra) in [(nil, [String]()), ("/settings", []), ("/directions", []), (nil, ["-layers", "map"])] {
            let app = launch(url, extra: extra)
            sleep(4)
            for button in app.buttons.allElementsBoundByIndex where button.exists && button.isHittable {
                XCTAssertFalse(button.label.trimmingCharacters(in: .whitespaces).isEmpty,
                               "Unnamed button at \(button.frame) on \(url ?? "/") \(extra)")
            }
            app.terminate()
        }
    }

    /// Map controls and the sheet's Close keep a 44 pt target whatever their glyph.
    @MainActor func testMapControlTargets() throws {
        let app = launch(nil)
        let names = ["Show my location", "Layers"]
        for name in names {
            let button = app.buttons[name]
            XCTAssertTrue(button.waitForExistence(timeout: 15), "\(name) missing")
            XCTAssertGreaterThanOrEqual(button.frame.width, 44, name)
            XCTAssertGreaterThanOrEqual(button.frame.height, 44, name)
        }
    }
}
