import XCTest

/// Search states that need taps, menus or pans (12 and 12b). They need the search proxy (`SERVER`) and a camera over
/// uptown Charlotte.
nonisolated final class SearchScreenshots: XCTestCase {
    private static let camera = "35.2271,-80.8431,14.5"
    private static let cafes = "/search?categoryId=amenity/cafe&categoryName=Cafe"

    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5000",
            "-session-token", "preview", "-camera", Self.camera,
        ] + arguments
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

    @MainActor private func drag(_ app: XCUIApplication, from: CGVector, to: CGVector) {
        app.coordinate(withNormalizedOffset: from).press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: to))
    }

    /// 12b: the Sort and Filters menus, a filter narrowing the list, and the Hours sheet.
    @MainActor func testFilterControls() throws {
        let app = launch(["-url", Self.cafes])
        let sort = app.buttons["Best match"].firstMatch
        XCTAssertTrue(sort.waitForExistence(timeout: 20))
        sleep(3)
        sort.tap()
        sleep(1)
        try save("light-search-sort-menu")
        app.buttons["Distance"].firstMatch.tap()
        sleep(1)

        let filters = app.buttons["Filters"].firstMatch
        filters.tap()
        sleep(1)
        try save("light-search-filters-menu")
        let outdoor = app.buttons["Outdoor Seating"].firstMatch
        XCTAssertTrue(outdoor.waitForExistence(timeout: 3))
        outdoor.tap()
        sleep(1)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.05, dy: 0.35)).tap()
        sleep(2)
        try save("light-search-filter-applied")

        app.buttons["Hours"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Apply"].waitForExistence(timeout: 5))
        app.buttons["Open at"].firstMatch.tap()
        sleep(1)
        let saturday = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Sat'")).firstMatch
        if saturday.exists { saturday.tap() }
        sleep(1)
        try save("light-search-hours-sheet")
        app.buttons["Apply"].tap()
        sleep(2)
        try save("light-search-hours-applied")
    }

    /// 12 checks 9 and 10: panning offers Search this area; a badge opens its place, and back shows the list again.
    @MainActor func testMapInteractions() throws {
        let app = launch(["-url", "/search?categoryId=amenity/cafe&categoryName=Coffee&categoryIconCategory=food_and_drink"])
        XCTAssertTrue(app.buttons["Best match"].waitForExistence(timeout: 20))
        sleep(4)
        drag(app, from: CGVector(dx: 0.2, dy: 0.3), to: CGVector(dx: 0.9, dy: 0.15))
        sleep(2)
        drag(app, from: CGVector(dx: 0.2, dy: 0.3), to: CGVector(dx: 0.9, dy: 0.15))
        let area = app.buttons["Search this area"]
        XCTAssertTrue(area.waitForExistence(timeout: 5))
        sleep(1)
        try save("light-search-this-area")
        area.tap()
        sleep(4)
        XCTAssertFalse(area.exists)
        try save("light-search-this-area-refreshed")

        let row = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Coffeehouse'")).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        row.tap()
        XCTAssertTrue(app.buttons["Directions"].waitForExistence(timeout: 10))
        sleep(3)
        try save("light-search-opened")
        app.buttons["Back"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Best match"].waitForExistence(timeout: 10))
        sleep(2)
        try save("light-search-back")
    }

    /// 12 check 5: an exact place name opens the place, and back lands on its results.
    @MainActor func testMatch() throws {
        let app = launch(["-url", "/search?q=freedom%20park"])
        XCTAssertTrue(app.buttons["Directions"].waitForExistence(timeout: 20))
        sleep(2)
        try save("light-search-match")
        app.buttons["Back"].firstMatch.tap()
        XCTAssertTrue(app.navigationBars["Search results"].waitForExistence(timeout: 10))
        sleep(1)
        try save("light-search-match-back")
    }

    /// 12 check 8: scrolling the cafes loads more pages.
    @MainActor func testPaging() throws {
        let app = launch(["-url", "/search?categoryId=amenity/cafe&categoryName=Coffee&categoryIconCategory=food_and_drink", "-sheet", "full"])
        XCTAssertTrue(app.buttons["Best match"].waitForExistence(timeout: 20))
        sleep(3)
        for _ in 0..<6 { drag(app, from: CGVector(dx: 0.5, dy: 0.85), to: CGVector(dx: 0.5, dy: 0.2)) }
        sleep(2)
        try save("light-search-paging")
    }
}

extension SearchScreenshots {
    /// 12 check 9, signed in with `search:auto_refresh`: panning refreshes on its own, showing Updating….
    @MainActor func testAutoRefresh() throws {
        let app = launch(["-url", "/search?categoryId=amenity/cafe&categoryName=Coffee&categoryIconCategory=food_and_drink"])
        XCTAssertTrue(app.buttons["Best match"].waitForExistence(timeout: 20))
        sleep(4)
        for _ in 0..<2 {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.3))
                .press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.15)))
            sleep(1)
        }
        XCTAssertTrue(app.staticTexts["Updating…"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Search this area"].exists)
        try save("light-search-auto-refresh")
    }
}
