import XCTest

/// 10c's screenshots against the throwaway proxy (`SERVER`, `SCREENSHOT_DIR`), which stands in a bookable restaurant,
/// hotel prices, an editor's listings and a configured Mangrove.
nonisolated final class PlaceBookingScreenshots: XCTestCase {
    private static let restaurant = "/place/way/323192233"

    @MainActor private func launch(_ url: String) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8795"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", url, "-sheet", "full"]
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    @MainActor func testPlanMenu() throws {
        let app = launch(Self.restaurant)
        let party = app.buttons["2 people"]
        XCTAssertTrue(party.waitForExistence(timeout: 20))
        party.tap()
        XCTAssertTrue(app.buttons["4 people"].waitForExistence(timeout: 5))
        try capture("light-place-booking-plan")
        app.buttons["4 people"].tap()
        XCTAssertTrue(app.staticTexts["See times for 4 people tonight"].waitForExistence(timeout: 5))
    }

    @MainActor func testReviewForm() throws {
        let app = launch("\(Self.restaurant)?tab=reviews")
        let write = app.buttons["Write a review"]
        XCTAssertTrue(write.waitForExistence(timeout: 20))
        write.tap()
        let stars = app.descendants(matching: .any).matching(NSPredicate(format: "value == %@", "0 / 5")).firstMatch
        XCTAssertTrue(stars.waitForExistence(timeout: 5))
        stars.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.5)).tap()
        let opinion = app.textFields["What was it like?"]
        opinion.tap()
        opinion.typeText("Great fried chicken and a lovely patio.")
        try capture("light-place-review-form")
        app.buttons["Post review"].tap()
        XCTAssertTrue(app.staticTexts["Sign in to Mangrove to post"].waitForExistence(timeout: 5))
        app.swipeUp(velocity: .slow)
        try capture("light-place-review-signin")
    }

    @MainActor func testListings() throws {
        let app = launch(Self.restaurant)
        XCTAssertTrue(app.staticTexts["Book a table"].waitForExistence(timeout: 20))
        let title = app.staticTexts["Business listings"]
        for _ in 0..<6 where !title.isHittable { app.swipeUp() }
        try capture("light-place-listings")
        app.buttons["Change"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Haberdish"].waitForExistence(timeout: 10))
        try capture("light-place-listings-picker")
    }
}
