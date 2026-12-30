import XCTest

/// Drives a running watch app from commands the host drops as files in a folder, in name order:
/// `<n>-shot-<name>`, `<n>-tap-<label>`, `<n>-press-<label>` (touch and hold), `<n>-crown-<delta>`, `<n>-wait-<seconds>`, `<n>-back`,
/// `<n>-delete-<label>`
/// (swipe the row and tap its delete action), `<n>-button-<label>` (the last hittable button with exactly that label,
/// as in a confirmation, else the last one, as in a bottom bar), `<n>-allow` (the location prompt), `<n>-notify` (the notification prompt), `<n>-home` (the app to the background), `<n>-activate` (back to the front), `<n>-dump-<name>` (the element tree, as a text file beside the shots) and `<n>-done`.
@MainActor
struct WatchControl {
    let app: XCUIApplication
    let folder: String
    let shots: String
    let deviceTag: String

    init(app: XCUIApplication, folder: String, shots: String) {
        self.app = app
        self.folder = folder
        self.shots = shots
        let name = ProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] ?? ""
        deviceTag = name.contains("42") ? "42mm" : name.contains("46") ? "46mm" : "watch"
    }

    func shot(_ name: String) {
        let url = URL(fileURLWithPath: shots).appendingPathComponent("\(name)-\(deviceTag).png")
        try? FileManager.default.createDirectory(atPath: shots, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: url)
    }

    func allowLocation() {
        for id in ["com.apple.Carousel", "app.parchment.watchkitapp"] {
            let allow = XCUIApplication(bundleIdentifier: id).buttons["Allow While Using App"]
            if allow.waitForExistence(timeout: 3) { return allow.tap() }
        }
    }

    func allowNotifications() {
        for id in ["com.apple.Carousel", "app.parchment.watchkitapp"] {
            let allow = XCUIApplication(bundleIdentifier: id).buttons["Allow"]
            if allow.waitForExistence(timeout: 3) { return allow.tap() }
        }
    }

    /// Carries out the host's commands in order until it says done.
    func run(for minutes: Double = 45) {
        let files = FileManager.default
        try? files.createDirectory(atPath: folder, withIntermediateDirectories: true)
        let deadline = Date.now.addingTimeInterval(minutes * 60)
        while Date.now < deadline {
            let names = ((try? files.contentsOfDirectory(atPath: folder)) ?? []).sorted { Int($0.split(separator: "-")[0]) ?? 0 < Int($1.split(separator: "-")[0]) ?? 0 }
            guard let next = names.first else {
                usleep(300_000)
                continue
            }
            try? files.removeItem(atPath: (folder as NSString).appendingPathComponent(next))
            let parts = next.split(separator: "-", maxSplits: 2).map(String.init)
            guard parts.count >= 2 else { continue }
            let argument = parts.count > 2 ? parts[2] : ""
            switch parts[1] {
            case "done": return
            case "shot": shot(argument)
            case "tap": tap(argument)
            case "press": element(argument).press(forDuration: 1.2)
            case "crown": XCUIDevice.shared.rotateDigitalCrown(delta: Double(argument) ?? 1, velocity: 1)
            case "wait": sleep(UInt32(argument) ?? 1)
            case "allow": allowLocation()
            case "notify": allowNotifications()
            case "home": XCUIDevice.shared.press(.home)
            case "activate": app.activate()
            case "dump": try? app.debugDescription.write(toFile: (shots as NSString).appendingPathComponent("\(argument).txt"), atomically: true, encoding: .utf8)
            case "button":
                let buttons = app.buttons.matching(NSPredicate(format: "label == %@", argument)).allElementsBoundByIndex
                (buttons.last { $0.isHittable } ?? buttons.last)?.tap()
            case "back":
                let back = app.navigationBars.buttons.element(boundBy: 0)
                if back.waitForExistence(timeout: 3) { back.tap() }
            case "delete":
                element(argument).swipeLeft()
                let delete = app.buttons["Delete"]
                if delete.waitForExistence(timeout: 3) { delete.tap() }
            default: break
            }
        }
    }

    /// Scrolls with the Crown until the element shows, up or down, then taps it; a label never found is skipped.
    private func tap(_ label: String) {
        let match = element(label)
        for delta in [0.4, 0.4, 0.4, 0.4, -2, -0.4, -0.4, -0.4] where !match.isHittable {
            XCUIDevice.shared.rotateDigitalCrown(delta: delta, velocity: 1)
            sleep(1)
        }
        if match.isHittable { match.tap() }
    }

    private func element(_ label: String) -> XCUIElement {
        let match = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
        _ = match.waitForExistence(timeout: 3)
        return match
    }
}
