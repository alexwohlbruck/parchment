import XCTest

/// The iPad card grows to full before its content scrolls, and pulling the content down from its top lowers it again,
/// as the phone's sheets do. Needs a server (`SERVER`) with search. `URL` picks the page, `ORIENTATION=landscape` turns
/// the iPad, `SCREENSHOT_DIR` and `PREFIX` keep the shots.
nonisolated final class CardScrollTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    @MainActor private func drag(_ app: XCUIApplication, x: CGFloat, from: CGFloat, to: CGFloat) {
        app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: from))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: to)),
                   withVelocity: .slow, thenHoldForDuration: 0.2)
        sleep(2)
    }

    @MainActor private func save(_ name: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        if let dir = env["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appending(path: "\(env["PREFIX"] ?? "card")-\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    @MainActor func testCardGrowsBeforeItsContentScrolls() throws {
        try XCTSkipUnless(UIDevice.current.userInterfaceIdiom == .pad, "the floating card is the wide layout's")
        XCUIDevice.shared.orientation = env["ORIENTATION"] == "landscape" ? .landscapeLeft : .portrait
        let app = XCUIApplication()
        app.launchArguments = [
            "-parchment-selected-server", env["SERVER"] ?? "http://localhost:5000", "-session-token", "preview",
            "-url", env["URL"] ?? "/search?categoryId=amenity/cafe&categoryName=Coffee&categoryIconCategory=food_and_drink",
            "-camera", "35.226,-80.846,14",
        ]
        app.launch()
        let header = app.buttons["Close"].firstMatch
        XCTAssertTrue(header.waitForExistence(timeout: 20))
        sleep(4)
        let x = (12 + 150) / app.frame.width
        let resting = header.frame.minY
        try save("half")

        drag(app, x: x, from: 0.9, to: 0.75)
        let grown = header.frame.minY
        try save("grown")
        XCTAssertLessThan(grown, resting - 100, "lifting the content grows the card instead of scrolling it")

        drag(app, x: x, from: 0.8, to: 0.5)
        XCTAssertEqual(header.frame.minY, grown, accuracy: 2, "at full the content scrolls")
        sleep(1)

        // A list longer than the card scrolls back to its top on the first pull; only then does the card follow.
        drag(app, x: x, from: 0.3, to: 0.75)
        if header.frame.minY < grown + 100 {
            XCTAssertEqual(header.frame.minY, grown, accuracy: 2, "a scrolled list returns to its top before the card moves")
            drag(app, x: x, from: 0.35, to: 0.65)
        }
        XCTAssertGreaterThan(header.frame.minY, grown + 100, "pulling the content down from its top lowers the card")
        try save("shrunk")
    }
}
