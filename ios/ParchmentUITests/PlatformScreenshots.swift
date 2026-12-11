import XCTest

/// Puts Parchment's widgets on a clean home screen, and shows the home and Lock Screens, for the platform shots. Launch the app once with `-platform-fixture YES`
/// first, which writes the widgets' snapshot and fixture; the shots themselves are taken with `simctl io screenshot`.
nonisolated final class PlatformScreenshots: XCTestCase {
    /// Which gallery pages to add, by index in the order the bundle declares widgets and their home screen families
    /// (`TEST_RUNNER_WIDGET_PAGES=1,0`): Leave by small and medium, then each widget after it.
    private var pages: [Int] {
        (ProcessInfo.processInfo.environment["WIDGET_PAGES"] ?? "0").split(separator: ",").compactMap { Int($0) }
    }

    @MainActor func testAddHomeScreenWidgets() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        home()
        removeWidgets(springboard)
        for page in pages { add(page, springboard) }
        home()
    }

    /// The home screen's icon and widget style (`TEST_RUNNER_HOME_STYLE`: Default, Dark, Clear or Tinted), for the
    /// tinted rendering shots.
    @MainActor func testStyleHomeScreen() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        home()
        edit(springboard)
        springboard.buttons["Edit"].tap()
        let customize = springboard.buttons["Customize"].firstMatch
        XCTAssertTrue(customize.waitForExistence(timeout: 5))
        customize.tap()
        sleep(2)
        let style = ProcessInfo.processInfo.environment["HOME_STYLE"] ?? "Tinted"
        let option = springboard.buttons[style].firstMatch
        if option.waitForExistence(timeout: 5) { option.tap() }
        sleep(2)
        try? springboard.debugDescription.write(toFile: "/tmp/p23i-ui-customize.txt", atomically: true, encoding: .utf8)
        home()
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

    /// Spotlight searching for a saved place from the fixture.
    @MainActor func testSpotlightSavedPlace() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        home()
        springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
            .press(forDuration: 0.05, thenDragTo: springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.8)))
        let spotlight = XCUIApplication(bundleIdentifier: "com.apple.Spotlight")
        sleep(2)
        spotlight.typeText("Joe Coffee")
        sleep(3)
        try? spotlight.debugDescription.write(toFile: "/tmp/p23-ui-spotlight.txt", atomically: true, encoding: .utf8)
    }

    /// The Shortcuts app's page for Parchment's App Shortcuts.
    @MainActor func testShortcutsApp() {
        let shortcuts = XCUIApplication(bundleIdentifier: "com.apple.shortcuts")
        shortcuts.launch()
        let parchment = shortcuts.buttons["Parchment"].firstMatch
        XCTAssertTrue(parchment.waitForExistence(timeout: 5))
        parchment.tap()
        sleep(2)
        try? shortcuts.debugDescription.write(toFile: "/tmp/p23-ui-shortcuts.txt", atomically: true, encoding: .utf8)
    }

    /// Tiles on Parchment's page in the Shortcuts app, by position: the first App Shortcut, then the first stop's.
    @MainActor func testRunDirectionsHomeShortcut() { runShortcut(at: CGVector(dx: 0.15, dy: 0.31)) }

    @MainActor func testRunDeparturesShortcut() { runShortcut(at: CGVector(dx: 0.15, dy: 0.64)) }

    @MainActor private func runShortcut(at tile: CGVector) {
        testShortcutsApp()
        XCUIApplication(bundleIdentifier: "com.apple.shortcuts").coordinate(withNormalizedOffset: tile).tap()
        sleep(6)
    }

    @MainActor private func home() {
        XCUIDevice.shared.press(.home)
        sleep(1)
        XCUIDevice.shared.press(.home)
        sleep(1)
    }

    @MainActor private func edit(_ springboard: XCUIApplication) {
        springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.75)).press(forDuration: 1.6)
        let fromWidget = springboard.buttons["Edit Home Screen"]
        if fromWidget.waitForExistence(timeout: 2) { fromWidget.tap() }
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

    @MainActor private func add(_ page: Int, _ springboard: XCUIApplication) {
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
        for _ in 0..<page {
            preview.firstMatch.swipeLeft()
            sleep(1)
        }
        addButton.tap()
        sleep(2)
        home()
    }
}
