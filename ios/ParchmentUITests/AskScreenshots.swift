import XCTest

/// 19's screenshots against the throwaway proxy's stand-in Ask (`SERVER`, `SCREENSHOT_DIR`, `APPEARANCE`), whose
/// answer cites production's places.
nonisolated final class AskScreenshots: XCTestCase {
    private var appearance: String { ProcessInfo.processInfo.environment["APPEARANCE"] ?? "light" }

    @MainActor private func launch(_ arguments: [String]) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8795"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-color-scheme", appearance,
                               "-camera", "35.2271,-80.8431,14"] + arguments
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    @MainActor func testAnswerTraceAndFollowUp() throws {
        let app = launch(["-url", "/ask?q=quiet%20coffee%20shops%20to%20work%20from"])
        XCTAssertTrue(app.staticTexts["Reading your question"].waitForExistence(timeout: 20)
                      || app.staticTexts["Finding places within a 10 minute walk"].waitForExistence(timeout: 5))
        try capture("\(appearance)-ask-running")
        XCTAssertTrue(app.staticTexts["Follow-ups"].waitForExistence(timeout: 30))
        sleep(2)
        try capture("\(appearance)-ask-answer")
        guard appearance == "light" else { return }
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Searched for")).firstMatch.tap()
        sleep(1)
        try capture("light-ask-trace-open")
        app.swipeUp()
        sleep(1)
        try capture("light-ask-sources")
        app.buttons["Which of these opens earliest?"].tap()
        XCTAssertTrue(app.staticTexts["Which of these opens earliest?"].waitForExistence(timeout: 5))
        sleep(6)
        try capture("light-ask-follow-up")
    }

    @MainActor func testHome() throws {
        let app = launch(["-url", "/ask"])
        XCTAssertTrue(app.textFields["Ask a question"].waitForExistence(timeout: 20))
        sleep(2)
        try capture("\(appearance)-ask-home")
    }

    @MainActor func testAboutAPlace() throws {
        let app = launch(["-url", "/ask?place=osm/way/1004216938&name=First%20Ward%20Park"])
        XCTAssertTrue(app.staticTexts["Ask about First Ward Park"].waitForExistence(timeout: 20))
        sleep(2)
        try capture("light-ask-about-place")
    }

    @MainActor func testStatesFromTheProxy() throws {
        let app = launch(["-url", "/ask?q=quiet%20coffee%20shops%20to%20work%20from"])
        sleep(10)
        try capture(ProcessInfo.processInfo.environment["SHOT"] ?? "light-ask-state")
    }

    @MainActor func testSearchSuggestion() throws {
        let app = launch(["-search", "where can I get good ramen near me"])
        XCTAssertTrue(app.staticTexts["Ask"].waitForExistence(timeout: 20))
        sleep(2)
        try capture("light-search-ask-suggestion")
    }
}
