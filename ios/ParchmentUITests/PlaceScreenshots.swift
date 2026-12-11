import XCTest

/// Place states a launch argument can't reach: the More menu and the photo viewer. They need the place proxy
/// (`SERVER`) and the fixture places in `10-place.md`.
nonisolated final class PlaceScreenshots: XCTestCase {
    @MainActor private func launch(_ path: String? = nil, camera: String? = nil) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview",
        ] + (path.map { ["-url", $0] } ?? []) + (camera.map { ["-camera", $0] } ?? [])
        app.launch()
        return app
    }

    @MainActor private func save(_ name: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        if let dir = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    @MainActor func testMoreMenu() throws {
        let app = launch(ProcessInfo.processInfo.environment["CAFE"] ?? "/place/node/12277427942")
        let more = app.buttons["More"]
        XCTAssertTrue(more.waitForExistence(timeout: 20))
        more.tap()
        XCTAssertTrue(app.buttons["Plan route"].waitForExistence(timeout: 5))
        sleep(1)
        try save("light-place-more-menu")
    }

    @MainActor func testGalleryViewer() throws {
        let app = launch(ProcessInfo.processInfo.environment["GALLERY"] ?? "/place/way/1004216938")
        let first = app.buttons["View photo 1 of 10"].firstMatch
        XCTAssertTrue(first.waitForExistence(timeout: 20))
        sleep(2)
        first.tap()
        let close = app.buttons["Close"].firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 5))
        app.swipeLeft()
        sleep(3)
        try save("light-place-gallery-viewer")
        close.tap()
        sleep(2)
        try save("light-place-gallery-closed")
    }

    /// Acceptance checks 1 and 2: a double tap on a POI zooms without opening it, a single tap opens it, and a
    /// tap on empty map leaves it open. The camera centres the cafe fixture's icon on screen.
    @MainActor func testPoiTap() throws {
        let app = launch(camera: "35.226004,-80.845956,18.5")
        sleep(10)
        let center = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        center.doubleTap()
        sleep(2)
        XCTAssertFalse(app.staticTexts["Waterbean Coffee"].exists)
        sleep(4)
        center.tap()
        XCTAssertTrue(app.staticTexts["Waterbean Coffee"].waitForExistence(timeout: 15))
        sleep(3)
        try save("light-place-poi-tap")
        // A street between icons.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.40, dy: 0.17)).tap()
        sleep(2)
        XCTAssertTrue(app.staticTexts["Waterbean Coffee"].exists)

        // Check 3: a second POI stacks on the first, and back returns to it.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.636, dy: 0.2765)).tap()
        sleep(5)
        try save("light-place-poi-second")
        XCTAssertTrue(app.staticTexts["Jimmy John's"].waitForExistence(timeout: 15))
        app.buttons["Back"].tap()
        XCTAssertTrue(app.staticTexts["Waterbean Coffee"].waitForExistence(timeout: 2))
        sleep(2)
        try save("light-place-poi-back")
    }

    /// Opens and closes the address and hours disclosures, for the disclosure recording.
    @MainActor func testDisclosures() throws {
        let app = launch(ProcessInfo.processInfo.environment["CAFE"] ?? "/place/node/12277427942")
        let address = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Address'")).firstMatch
        XCTAssertTrue(address.waitForExistence(timeout: 20))
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4)))
        sleep(2)
        for _ in 0..<2 {
            address.tap()
            sleep(2)
            try save("light-place-address-open")
            address.tap()
            sleep(2)
        }
        let hours = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Hours'")).firstMatch
        XCTAssertTrue(hours.exists)
        for _ in 0..<2 {
            hours.tap()
            sleep(2)
            hours.tap()
            sleep(2)
        }
    }
}
