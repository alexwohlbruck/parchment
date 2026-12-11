import XCTest

/// 17f's public canvas, signed out, against the throwaway proxy (`tok-fixture` resolves; anything else is gone).
nonisolated final class PublicCanvasScreenshots: XCTestCase {
    @MainActor private func launch(_ token: String, signedIn: Bool = false) -> XCUIApplication {
        let server = ProcessInfo.processInfo.environment["SERVER"] ?? "http://localhost:8793"
        let app = XCUIApplication()
        app.launchArguments = ["-parchment-selected-server", server, "-url", "/c/\(token)", "-sheet", "half"]
        if signedIn { app.launchArguments += ["-session-token", "preview"] }
        app.launch()
        return app
    }

    @MainActor private func capture(_ name: String) throws {
        sleep(1)
        guard let directory = ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: directory).appending(path: "\(name).png"))
    }

    @MainActor func testSignedOutCanvas() throws {
        let app = launch("tok-fixture")
        XCTAssertTrue(app.staticTexts["Marks"].waitForExistence(timeout: 20))
        sleep(3)
        try capture("light-canvas-public")
        app.staticTexts["Lunch"].firstMatch.tap()
        sleep(2)
        try capture("light-canvas-public-mark")
    }

    @MainActor func testSignedInOpensInTheContentSheet() throws {
        let app = launch("tok-fixture", signedIn: true)
        XCTAssertTrue(app.staticTexts["Marks"].waitForExistence(timeout: 20))
        try capture("light-canvas-public-signed-in")
    }

    @MainActor func testRevokedLink() throws {
        let app = launch("tok-revoked")
        XCTAssertTrue(app.staticTexts["This link no longer works"].waitForExistence(timeout: 20))
        try capture("light-canvas-public-gone")
    }
}
