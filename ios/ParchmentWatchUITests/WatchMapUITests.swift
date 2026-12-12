import XCTest

/// Drives the watch map (31i): Crown, drag, double-tap and Recentre, with a screenshot at each step. Needs
/// `ios/scripts/watch-test-tiles.py` running on port 8731.
nonisolated final class WatchMapUITests: XCTestCase {
    private let manifest = ProcessInfo.processInfo.environment["WATCH_TILE_MANIFEST"] ?? "http://localhost:8731/manifest.json"
    private let shots = ProcessInfo.processInfo.environment["WATCH_SHOTS"] ?? "/tmp/pm-w31i-shots"

    @MainActor private func launch(_ screen: String, fixture: String = "home", showsMap: Bool = true) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-fixture", fixture, "-watch-screen", screen, "-watch-tile-manifest", manifest, "-watch-frame-stats", "YES"]
        app.launch()
        if showsMap { XCTAssertTrue(map(app).waitForExistence(timeout: 10)) }
        return app
    }

    @MainActor private func map(_ app: XCUIApplication) -> XCUIElement {
        app.descendants(matching: .any)["map"].firstMatch
    }

    @MainActor private func shot(_ name: String) {
        let url = URL(fileURLWithPath: shots).appendingPathComponent("\(name)-\(deviceTag).png")
        try? FileManager.default.createDirectory(atPath: shots, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: url)
    }

    private var deviceTag: String {
        ProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"].map { $0.contains("42") ? "42mm" : $0.contains("46") ? "46mm" : "watch" } ?? "watch"
    }

    @MainActor func testIdleZoomPanAndRecentre() {
        let app = launch("map")
        sleep(3)
        shot("31i-map-follow")

        XCUIDevice.shared.rotateDigitalCrown(delta: 0.5, velocity: 1)
        sleep(3)
        shot("31i-map-zoomed")

        XCUIDevice.shared.rotateDigitalCrown(delta: -1, velocity: 1)
        sleep(3)
        shot("31i-map-zoomed-out")

        let target = map(app)
        let centre = target.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        centre.press(forDuration: 0.05, thenDragTo: target.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.25)), withVelocity: .fast,
                     thenHoldForDuration: 0)
        sleep(3)
        shot("31i-map-panned")

        target.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.6)).doubleTap()
        sleep(3)
        shot("31i-map-double-tapped")

        app.buttons["Show my location"].firstMatch.tap()
        sleep(3)
        shot("31i-map-recentred")
    }

    /// A scripted 10 s pan for the frame log (`log stream --predicate 'category == "map-frames"'`).
    @MainActor func testTenSecondPan() {
        let app = launch("map")
        sleep(2)
        let target = map(app)
        let end = Date().addingTimeInterval(10)
        var flip = false
        while Date() < end {
            let from = target.coordinate(withNormalizedOffset: CGVector(dx: flip ? 0.2 : 0.8, dy: 0.5))
            let to = target.coordinate(withNormalizedOffset: CGVector(dx: flip ? 0.8 : 0.2, dy: flip ? 0.3 : 0.7))
            from.press(forDuration: 0.02, thenDragTo: to, withVelocity: .default, thenHoldForDuration: 0)
            flip.toggle()
        }
        sleep(1)
    }

    /// Crown turns quickly through several levels, then rests: requests should only follow the resting level.
    @MainActor func testCrownFlick() {
        _ = launch("map")
        sleep(3)
        XCUIDevice.shared.rotateDigitalCrown(delta: -1.3, velocity: 3)
        sleep(3)
        shot("31i-map-flicked")
    }

    /// Run with the test server's `delay` file at a few seconds: the parent level stays scaled while the next one loads.
    @MainActor func testOverzoomWhileLoading() {
        _ = launch("map")
        sleep(16)
        shot("31i-map-before-zoom")
        XCUIDevice.shared.rotateDigitalCrown(delta: 0.4, velocity: 1)
        sleep(1)
        shot("31i-map-loading")
        sleep(16)
        shot("31i-map-loaded")
    }

    @MainActor func testRouteAndPlace() {
        _ = launch("map-route")
        sleep(3)
        shot("31i-map-route")
        let place = launch("map-place")
        sleep(3)
        shot("31i-map-pin")
        place.terminate()
    }

    /// The map as a preview: in the route overview's list and on guidance's third page.
    @MainActor func testPreviews() {
        let route = launch("route", showsMap: false)
        route.swipeUp()
        sleep(3)
        shot("31i-preview-route")
        _ = launch("guidance-map", fixture: "guidance-walk")
        sleep(3)
        shot("31i-preview-guidance")
    }

    /// Home's single Map row, and the previews on a search result and a friend's page, each opening the full map.
    @MainActor func testHomeResultAndFriend() {
        let home = launch("home", showsMap: false)
        XCTAssertEqual(home.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Map'")).count, 1)
        sleep(2)
        shot("31i-home")

        let result = launch("result", showsMap: false)
        result.swipeUp()
        sleep(3)
        shot("31i-preview-result")
        map(result).tap()
        XCTAssertTrue(result.buttons["Show my location"].waitForExistence(timeout: 5))
        sleep(2)
        shot("31i-map-result")

        let friend = launch("friend", showsMap: false)
        friend.swipeUp()
        sleep(3)
        shot("31i-preview-friend")
        map(friend).tap()
        XCTAssertTrue(friend.buttons["Sam Rivera"].waitForExistence(timeout: 5))
        sleep(2)
        shot("31i-map-friend")
    }

    @MainActor func testCredits() {
        let app = launch("map")
        app.buttons["Map data"].tap()
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "OpenStreetMap")).firstMatch.waitForExistence(timeout: 5))
        sleep(1)
        shot("31i-map-credits")
    }
}
