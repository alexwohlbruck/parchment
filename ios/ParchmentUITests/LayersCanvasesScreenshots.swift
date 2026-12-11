import XCTest

/// 13f's screenshots and writes that need taps, against the realtime fixture with the library stand-in behind it
/// (`SERVER`, `USER_JSON`, `SCREENSHOT_DIR`). The stand-in's state shows what reached the server.
nonisolated final class LayersCanvasesScreenshots: XCTestCase {
    @MainActor private func launch(_ url: String) -> XCUIApplication {
        let environment = ProcessInfo.processInfo.environment
        let server = environment["SERVER"] ?? "http://localhost:5066"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", url, "-sheet", "full"]
        if let user = environment["USER_JSON"] {
            app.launchArguments += ["-parchment-user:\(server)", "<\(Data(user.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    @MainActor private func scrollTo(_ element: XCUIElement, in app: XCUIApplication) {
        for _ in 0..<8 where !(element.exists && element.isHittable) { app.swipeUp(velocity: .slow) }
    }

    /// The banner sits in its own window: tap where its Undo is.
    @MainActor private func tapUndo(_ app: XCUIApplication) {
        sleep(1)
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: 306, dy: 797)).tap()
    }

    @MainActor func testLayersWithAGroupOpen() throws {
        let app = launch("/library/layers")
        XCTAssertTrue(app.staticTexts["Friends"].waitForExistence(timeout: 15))
        let hiking = app.staticTexts["Hiking"].firstMatch
        scrollTo(hiking, in: app)
        hiking.tap()
        app.swipeUp(velocity: .slow)
        XCTAssertTrue(app.staticTexts["Trailheads"].waitForExistence(timeout: 5))
        try capture(ProcessInfo.processInfo.environment["LAYERS_NAME"] ?? "light-library-layers")
    }

    @MainActor func testLayerStore() throws {
        let app = launch("/library/layers")
        let store = app.buttons["Layer store"]
        XCTAssertTrue(store.waitForExistence(timeout: 15))
        store.tap()
        XCTAssertTrue(app.navigationBars["Layer store"].waitForExistence(timeout: 5))
        try capture("light-layer-store")
        app.staticTexts["Cycling"].firstMatch.tap()
        sleep(1)
        try capture("light-layer-store-detail")
    }

    @MainActor func testAddBundleThenDeleteAndUndo() throws {
        let app = launch("/library/layers")
        app.buttons["Layer store"].firstMatch.tap()
        let add = app.buttons["Add"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 5))
        add.tap()
        sleep(2)
        app.navigationBars["Layer store"].buttons.firstMatch.tap()
        let friends = app.staticTexts["Friends"].firstMatch
        XCTAssertTrue(friends.waitForExistence(timeout: 5))
        friends.press(forDuration: 1)
        app.buttons["Delete layer"].tap()
        app.sheets.buttons["Delete"].firstMatch.tap()
        XCTAssertTrue(friends.waitForNonExistence(timeout: 5))
        tapUndo(app)
        XCTAssertTrue(friends.waitForExistence(timeout: 5))
    }

    @MainActor func testNewGroupRenameAndArchive() throws {
        let app = launch("/library/layers")
        app.buttons["New"].firstMatch.tap()
        app.buttons["New group"].tap()
        let name = app.textFields["Enter group name"]
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText("Trails")
        app.buttons["Save"].tap()
        let trails = app.staticTexts["Trails"].firstMatch
        scrollTo(trails, in: app)
        XCTAssertTrue(trails.exists)
        trails.press(forDuration: 1)
        app.buttons["Edit group"].tap()
        let field = app.textFields["Enter group name"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText(" & peaks")
        app.buttons["Save"].tap()
        let renamed = app.staticTexts["Trails & peaks"].firstMatch
        XCTAssertTrue(renamed.waitForExistence(timeout: 5))
        let murals = app.staticTexts["Mural spots"].firstMatch
        scrollTo(murals, in: app)
        murals.press(forDuration: 1)
        app.buttons["Move to group"].tap()
        app.buttons["Trails & peaks"].firstMatch.tap()
        sleep(1)
        renamed.press(forDuration: 1)
        app.buttons["Archive"].tap()
        XCTAssertTrue(renamed.waitForNonExistence(timeout: 5))
    }

    @MainActor func testArchivedLayers() throws {
        let app = launch("/library/archive/layers")
        XCTAssertTrue(app.staticTexts["Old survey"].waitForExistence(timeout: 15))
        try capture("light-library-archive-layers")
    }

    @MainActor func testCreatePrivateCanvas() throws {
        let app = launch("/library/canvases")
        let add = app.buttons["New canvas"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let name = app.textFields["Canvas name"]
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText("Rooftop gardens")
        app.staticTexts["Private"].tap()
        app.staticTexts["Privacy"].swipeDown(velocity: .slow)
        try capture("light-canvas-create")
        app.buttons["Create"].tap()
        sleep(2)
    }

    @MainActor func testRenameAndDeleteCanvas() throws {
        let app = launch("/library/canvases")
        let flood = app.staticTexts["Flood zones"].firstMatch
        XCTAssertTrue(flood.waitForExistence(timeout: 15))
        flood.press(forDuration: 1)
        app.buttons["Rename"].tap()
        let name = app.textFields["Canvas name"]
        XCTAssertTrue(name.waitForExistence(timeout: 5))
        name.tap()
        name.typeText(" 2027")
        app.buttons["Save"].tap()
        let renamed = app.staticTexts["Flood zones 2027"].firstMatch
        XCTAssertTrue(renamed.waitForExistence(timeout: 5))
        app.staticTexts["Murals of Charlotte"].press(forDuration: 1)
        app.buttons["Delete"].tap()
        app.sheets.buttons["Delete"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Murals of Charlotte"].waitForNonExistence(timeout: 5))
    }
}
