import XCTest

/// The canvas editor's states over the fixture canvas, against a stand-in serving it (`SERVER`, `SCREENSHOT_DIR`,
/// `SHOT_PREFIX`).
nonisolated final class CanvasEditorScreenshots: XCTestCase {
    @MainActor private func launch(sheet: String = "half") -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8797"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-url", "/canvases/cv-fixture1", "-sheet", sheet]
        app.launch()
        XCTAssertTrue(app.staticTexts["Coffee stops"].waitForExistence(timeout: 30))
        sleep(4)
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        let env = ProcessInfo.processInfo.environment
        guard let directory = env["SCREENSHOT_DIR"] else { return }
        let file = "ios-\(env["SHOT_PREFIX"] ?? "")\(name).png"
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: file))
    }

    @MainActor private func tool(_ app: XCUIApplication, _ name: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name)).allElementsBoundByIndex
            .first { $0.frame.height >= 40 && $0.isHittable } ?? app.buttons[name].firstMatch
    }

    @MainActor private func pan(_ app: XCUIApplication, from: CGVector, to: CGVector) {
        app.coordinate(withNormalizedOffset: from).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: to))
        sleep(2)
    }

    @MainActor private func placeTwo(_ app: XCUIApplication) {
        let add = app.buttons["Add point"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 5))
        add.tap()
        pan(app, from: CGVector(dx: 0.7, dy: 0.3), to: CGVector(dx: 0.45, dy: 0.2))
        add.tap()
        pan(app, from: CGVector(dx: 0.3, dy: 0.35), to: CGVector(dx: 0.45, dy: 0.2))
    }

    @MainActor func test1Idle() throws {
        _ = launch()
        try capture("idle")
    }

    @MainActor func test2Line() throws {
        let app = launch()
        tool(app, "Line").tap()
        try capture("line-armed")
        placeTwo(app)
        try capture("line-drawing")
    }

    @MainActor func test3Style() throws {
        let app = launch()
        tool(app, "Line").tap()
        sleep(1)
        app.buttons.matching(NSPredicate(format: "label IN %@", ["Style", "More options"])).firstMatch.tap()
        sleep(2)
        try capture("style")
    }

    @MainActor func test4Polygon() throws {
        let app = launch()
        tool(app, "Polygon").tap()
        placeTwo(app)
        try capture("polygon")
    }

    @MainActor func test5Text() throws {
        let app = launch()
        tool(app, "Text").tap()
        try capture("text")
    }

    @MainActor func test6Erase() throws {
        let app = launch()
        tool(app, "Erase").tap()
        try capture("erase")
    }

    @MainActor func test7Selected() throws {
        let app = launch()
        app.staticTexts["Romare Bearden Park"].firstMatch.tap()
        sleep(2)
        try capture("selected")
    }

    @MainActor func test8Legend() throws {
        let app = launch()
        app.buttons["Legend"].firstMatch.tap()
        try capture("legend")
    }

    @MainActor func test9Stack() throws {
        _ = launch(sheet: "full")
        try capture("stack")
    }
}
