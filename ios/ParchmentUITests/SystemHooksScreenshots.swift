import XCTest

/// 23h's shots: the icon's quick actions, Spotlight finding library items, and directions to a contact. Launch the app
/// once with `-platform-fixture YES` first. `TEST_RUNNER_SHOT_SUFFIX` (e.g. `dark`) names the appearance in the files.
nonisolated final class SystemHooksScreenshots: XCTestCase {
    private static let directory = "/tmp/parchment-native/23h"

    @MainActor func testQuickActions() {
        openQuickActions()
        shot("23h-quick-actions")
    }

    @MainActor func testQuickActionOpensDirections() {
        let springboard = openQuickActions()
        springboard.buttons["Directions to Home"].firstMatch.tap()
        sleep(6)
        shot("23h-quick-action-directions")
    }

    @MainActor func testSpotlightLibraryItems() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        home()
        springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
            .press(forDuration: 0.05, thenDragTo: springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.8)))
        sleep(2)
        XCUIApplication(bundleIdentifier: "com.apple.Spotlight").typeText("Weekend in Brooklyn")
        sleep(3)
        shot("23h-spotlight-canvas")
    }

    @MainActor func testDirectionsToAContact() {
        let app = XCUIApplication()
        app.launchArguments += ["-url", "/directions", "-expand", "focus:1"]
        app.launch()
        let choose = app.buttons["Choose a contact"]
        XCTAssertTrue(choose.waitForExistence(timeout: 10))
        shot("23h-contact-row")
        choose.tap()
        sleep(3)
        shot("23h-contact-picker")
        let kate = app.staticTexts["Kate Bell"].firstMatch
        if kate.waitForExistence(timeout: 5) {
            kate.tap()
            sleep(2)
            shot("23h-contact-address")
            app.cells.containing(NSPredicate(format: "label CONTAINS[c] 'Hillsborough' OR label CONTAINS[c] 'Delta'")).firstMatch.tap()
            sleep(6)
            shot("23h-contact-directions")
        }
    }

    @discardableResult
    @MainActor private func openQuickActions() -> XCUIApplication {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        home()
        let icon = springboard.icons["Parchment"]
        XCTAssertTrue(icon.waitForExistence(timeout: 5))
        for _ in 0..<4 where !icon.isHittable {
            springboard.swipeLeft()
            sleep(1)
        }
        icon.press(forDuration: 1.5)
        sleep(2)
        return springboard
    }

    @MainActor private func home() {
        XCUIDevice.shared.press(.home)
        sleep(1)
        XCUIDevice.shared.press(.home)
        sleep(1)
    }

    @MainActor private func shot(_ name: String) {
        let suffix = ProcessInfo.processInfo.environment["SHOT_SUFFIX"].map { "-\($0)" } ?? ""
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "\(Self.directory)/\(name)\(suffix).png"))
    }
}
