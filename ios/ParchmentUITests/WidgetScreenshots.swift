import XCTest

/// Puts Parchment's widgets on a clean home screen, and shows the home and Lock Screens, for the platform shots. Launch the app once with `-platform-fixture YES`
/// first, which writes the widgets' snapshot; the shots themselves are taken with `simctl io screenshot`.
nonisolated final class WidgetScreenshots: XCTestCase {
    /// Gallery pages, in the order the bundle declares the families.
    private enum Page: Int {
        case departuresSmall, departuresMedium, tripTime, directionsHome
    }

    @MainActor func testAddHomeScreenWidgets() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        home()
        removeWidgets(springboard)
        for page in [Page.departuresMedium, .directionsHome, .tripTime] { add(page, springboard) }
        home()
    }

    /// Back to the first page, for a shot after the app has run.
    @MainActor func testShowHomeScreen() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for label in ["Allow While Using App", "Allow"] where springboard.buttons[label].exists {
            springboard.buttons[label].tap()
            sleep(1)
        }
        home()
    }

    /// Locks and wakes to the Lock Screen, for the Live Activity and accessory shots.
    @MainActor func testShowLockScreen() {
        XCUIDevice.shared.perform(NSSelectorFromString("pressLockButton"))
        sleep(2)
        XCUIDevice.shared.press(.home)
        sleep(2)
    }

    @MainActor private func home() {
        XCUIDevice.shared.press(.home)
        sleep(1)
        XCUIDevice.shared.press(.home)
        sleep(1)
    }

    @MainActor private func edit(_ springboard: XCUIApplication) {
        springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.75)).press(forDuration: 1.6)
        XCTAssertTrue(springboard.buttons["Edit"].waitForExistence(timeout: 5))
    }

    @MainActor private func removeWidgets(_ springboard: XCUIApplication) {
        edit(springboard)
        let widgets = springboard.icons.matching(NSPredicate(format: "value BEGINSWITH 'Widget'"))
        while widgets.count > 0 {
            let frame = widgets.element(boundBy: 0).frame
            springboard.coordinate(withNormalizedOffset: .zero)
                .withOffset(CGVector(dx: frame.minX + 8, dy: frame.minY + 8)).tap()
            let remove = springboard.buttons["Remove"]
            XCTAssertTrue(remove.waitForExistence(timeout: 3))
            remove.tap()
            sleep(1)
        }
        home()
    }

    @MainActor private func add(_ page: Page, _ springboard: XCUIApplication) {
        edit(springboard)
        springboard.buttons["Edit"].tap()
        springboard.buttons["Add Widget"].firstMatch.tap()
        let search = springboard.searchFields.firstMatch
        XCTAssertTrue(search.waitForExistence(timeout: 5))
        search.tap()
        search.typeText("Parchment")
        springboard.cells["Parchment"].firstMatch.tap()
        let addButton = springboard.buttons[" Add Widget"]
        XCTAssertTrue(addButton.waitForExistence(timeout: 5))
        let preview = springboard.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Parchment, '"))
        for _ in 0..<page.rawValue {
            preview.firstMatch.swipeLeft()
            sleep(1)
        }
        addButton.tap()
        sleep(2)
        home()
    }
}
