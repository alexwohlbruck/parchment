import XCTest

/// Guidance on the watch with no phone (31k), against the native test server. Signs in by email, starts a trip to Work,
/// then follows commands dropped as files in `WATCH_CONTROL` while the host replays the walk into the simulator's
/// location: `<n>-shot-<name>`, `<n>-tap-<label>`, `<n>-crown-<delta>`, `<n>-wait-<seconds>`, and `<n>-done`.
nonisolated final class WatchGuidanceUITests: XCTestCase {
    private let server = ProcessInfo.processInfo.environment["WATCH_SERVER"] ?? "http://localhost:8790"
    private let shots = ProcessInfo.processInfo.environment["WATCH_SHOTS"] ?? "/tmp/pm-31k-shots"
    private let control = ProcessInfo.processInfo.environment["WATCH_CONTROL"] ?? "/tmp/pm-31k-control"
    /// The mode button to pick before Start, e.g. *Transit*.
    private let mode = ProcessInfo.processInfo.environment["WATCH_MODE"]

    @MainActor private func shot(_ name: String) {
        let url = URL(fileURLWithPath: shots).appendingPathComponent("\(name)-\(deviceTag).png")
        try? FileManager.default.createDirectory(atPath: shots, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: url)
    }

    private var deviceTag: String {
        ProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"].map { $0.contains("42") ? "42mm" : $0.contains("46") ? "46mm" : "watch" } ?? "watch"
    }

    @MainActor private func allowLocation() {
        for id in ["com.apple.Carousel", "app.parchment.watchkitapp"] {
            let allow = XCUIApplication(bundleIdentifier: id).buttons["Allow While Using App"]
            if allow.waitForExistence(timeout: 3) { return allow.tap() }
        }
    }

    @MainActor func testGuidesAWalkWithNoPhone() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server, "-watch-tile-manifest", "\(server)/tiles/raster/manifest",
                               "-watch-typed-email", "magellan@parchment.test", "-watch-typed-code", "12345678"]
        app.launch()

        let useEmail = app.buttons["Use email"]
        if useEmail.waitForExistence(timeout: 8) {
            useEmail.tap()
            XCTAssertTrue(app.textFields["Code"].waitForExistence(timeout: 10))
        }
        let work = app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Work'")).firstMatch
        XCTAssertTrue(work.waitForExistence(timeout: 15), "home fills from the server with no phone")
        allowLocation()
        work.tap()
        let start = app.buttons["Start"]
        XCTAssertTrue(start.waitForExistence(timeout: 15))
        if let mode {
            app.buttons[mode].tap()
            sleep(4)
            for _ in 0..<6 where !start.exists {
                XCUIDevice.shared.rotateDigitalCrown(delta: 0.3, velocity: 1)
                sleep(1)
            }
            XCTAssertTrue(start.waitForExistence(timeout: 15))
        }
        sleep(4)
        shot("31k-start")
        start.tap()
        allowLocation()
        run(app)
    }

    /// *Guide on* from the account page, on a watch already signed in.
    @MainActor func testGuideOnSettings() {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server]
        app.launch()
        let account = app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Signed in'")).firstMatch
        for _ in 0..<12 where !account.isHittable {
            XCUIDevice.shared.rotateDigitalCrown(delta: 0.5, velocity: 1)
            sleep(1)
        }
        account.tap()
        let guideOn = app.buttons.containing(NSPredicate(format: "label BEGINSWITH 'Guide on'")).firstMatch
        XCTAssertTrue(guideOn.waitForExistence(timeout: 5))
        guideOn.tap()
        sleep(2)
        shot("31k-guide-on")
        XCUIDevice.shared.rotateDigitalCrown(delta: 1, velocity: 1)
        sleep(1)
        shot("31k-guide-on-lower")
    }

    /// Carries out the host's commands in order until it says done.
    @MainActor private func run(_ app: XCUIApplication) {
        let files = FileManager.default
        try? files.createDirectory(atPath: control, withIntermediateDirectories: true)
        let deadline = Date.now.addingTimeInterval(45 * 60)
        while Date.now < deadline {
            let names = ((try? files.contentsOfDirectory(atPath: control)) ?? []).sorted { Int($0.split(separator: "-")[0]) ?? 0 < Int($1.split(separator: "-")[0]) ?? 0 }
            guard let next = names.first else {
                usleep(300_000)
                continue
            }
            try? files.removeItem(atPath: (control as NSString).appendingPathComponent(next))
            let parts = next.split(separator: "-", maxSplits: 2).map(String.init)
            guard parts.count >= 2 else { continue }
            let argument = parts.count > 2 ? parts[2] : ""
            switch parts[1] {
            case "done": return
            case "shot": shot(argument)
            case "tap":
                let element = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", argument)).firstMatch
                if element.waitForExistence(timeout: 3) { element.tap() }
            case "crown": XCUIDevice.shared.rotateDigitalCrown(delta: Double(argument) ?? 1, velocity: 1)
            case "wait": sleep(UInt32(argument) ?? 1)
            default: break
            }
        }
    }
}
