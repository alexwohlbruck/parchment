import XCTest

/// The identity sheets' later steps (13 · *Screenshots*), which only taps reach. Point `SERVER` at the
/// realtime fixture with an identity stub behind it, and set `SCREENSHOT_DIR`.
nonisolated final class IdentityScreenshots: XCTestCase {
    /// `user` is the cached user the account opens with; match the stub's.
    @MainActor private func launch(route: String, user: String? = nil) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:5055"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-session-token", "preview", "-route", route]
        if let user {
            let json = #"{"id":"\#(user)","email":"fixture@parchment.test","firstName":"Ferdinand","lastName":"Magellan","alias":"magellan","picture":null}"#
            app.launchArguments += ["-parchment-user:\(server)", "<\(Data(json.utf8).map { String(format: "%02x", $0) }.joined())>"]
        }
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        let screenshot = XCUIScreen.main.screenshot()
        if let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] {
            try screenshot.pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
        }
        add(XCTAttachment(screenshot: screenshot))
    }

    @MainActor func testSetupCheckAndPasskeyOffer() throws {
        let app = launch(route: "identity-setup")
        let check = app.buttons["Check my copy"]
        XCTAssertTrue(check.waitForExistence(timeout: 15))
        app.swipeUp()
        check.tap()
        try capture("light-identity-setup-check")

        let showAgain = app.buttons["Show my words again"]
        XCTAssertTrue(showAgain.waitForExistence(timeout: 5))
        showAgain.tap()
        app.buttons["Continue"].tap()
        XCTAssertTrue(app.staticTexts["Add a passkey for recovery?"].waitForExistence(timeout: 15))
        try capture("light-identity-passkey-offer")
    }

    @MainActor func testRestoreWordsWithAnError() throws {
        let app = launch(route: "identity-restore", user: "u-restore")
        let words = app.buttons["Use recovery words instead"]
        XCTAssertTrue(words.waitForExistence(timeout: 15))
        try capture("light-identity-restore-choose")
        words.tap()
        let field = app.textFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText("abandon amount liar amount expire adjust cage candy arch gather drum bullet absurd math era live bid rhythm alien crouch range attend journey")
        app.buttons["Restore"].tap()
        XCTAssertTrue(app.staticTexts["Enter all 24 words"].waitForExistence(timeout: 10))
        try capture("light-identity-restore-words")
    }
}
