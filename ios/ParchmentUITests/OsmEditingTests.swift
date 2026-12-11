import XCTest

/// 26's acceptance checks against the screenshot proxy (`SERVER`) with `-osm-fixture`, which answers every note and
/// edit write locally: nothing reaches OpenStreetMap.
nonisolated final class OsmEditingTests: XCTestCase {
    private static let dyadCoffee = "/edit/node/11050048012"

    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5126"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-osm-fixture", "YES", "-sheet", "full"] + arguments
        app.launch()
        return app
    }

    @MainActor func testCommentThenResolveThenReopen() {
        let app = launch(["-url", "/note/4924649"])
        let field = app.textViews["Add a comment..."].exists ? app.textViews["Add a comment..."] : app.textFields["Add a comment..."]
        XCTAssertTrue(field.waitForExistence(timeout: 20))
        field.tap()
        field.typeText("Still no sign on the door")
        XCTAssertTrue(app.buttons["Comment & resolve"].exists)
        app.buttons["Comment"].tap()
        XCTAssertTrue(app.staticTexts["Still no sign on the door"].waitForExistence(timeout: 5))
        app.buttons["Resolve"].tap()
        XCTAssertTrue(app.staticTexts["Resolved"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["parchment-tester resolved this note"].exists)
        app.buttons["Reopen"].tap()
        XCTAssertTrue(app.staticTexts["Open"].waitForExistence(timeout: 5))
    }

    @MainActor func testAddNoteFromTheMapMenu() {
        let app = launch(["-camera", "35.2271,-80.8431,16", "-context-menu", "35.2271,-80.8431"])
        let add = app.buttons["Add note"]
        XCTAssertTrue(add.waitForExistence(timeout: 20))
        add.tap()
        let field = app.textViews.firstMatch.exists ? app.textViews.firstMatch : app.textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        field.typeText("Bench is gone")
        app.buttons["Submit note"].tap()
        XCTAssertTrue(app.staticTexts["Note #9000001"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.staticTexts["Bench is gone"].exists)
    }

    @MainActor func testFeatureChipCyclesAndEditSaves() {
        let app = launch(["-url", Self.dyadCoffee, "-expand", "features"])
        let chip = app.buttons["Outdoor Seating"]
        XCTAssertTrue(chip.waitForExistence(timeout: 20))
        chip.tap()
        XCTAssertEqual(chip.value as? String, "yes")
        chip.tap()
        XCTAssertEqual(chip.value as? String, "no")
        let save = app.buttons["Save to OpenStreetMap"]
        while !save.isHittable { app.swipeUp() }
        save.tap()
        XCTAssertTrue(app.staticTexts["Saved to OpenStreetMap"].waitForExistence(timeout: 10))
    }

    @MainActor func testMarkAsClosed() {
        let app = launch(["-url", Self.dyadCoffee])
        let mark = app.buttons["Mark as closed"].firstMatch
        XCTAssertTrue(mark.waitForExistence(timeout: 20))
        mark.tap()
        XCTAssertTrue(app.staticTexts["Dyad Coffee has closed for good"].waitForExistence(timeout: 5))
        let submit = app.buttons["Mark as closed"].firstMatch
        while !submit.isHittable { app.swipeUp() }
        submit.tap()
        XCTAssertTrue(app.staticTexts["Saved to OpenStreetMap"].waitForExistence(timeout: 10))
    }

    @MainActor func testAddAPlaceFindsTypesThenShowsDuplicates() {
        let app = launch(["-url", "/edit/new?lat=35.2347&lng=-80.8216"])
        let search = app.textFields["Search place types…"]
        XCTAssertTrue(search.waitForExistence(timeout: 20))
        search.tap()
        search.typeText("caf")
        let cafe = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Cafe,")).firstMatch
        XCTAssertTrue(cafe.waitForExistence(timeout: 10))
        cafe.tap()
        XCTAssertTrue(app.staticTexts["Similar places nearby"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Add to OpenStreetMap"].exists || { app.swipeUp(); return app.buttons["Add to OpenStreetMap"].exists }())
    }
}
