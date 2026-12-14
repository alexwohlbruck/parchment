import XCTest

/// 31m and Share arrival on a watch paired with a running phone, against the native test server: the phone signs the
/// watch in and sends its read keys, then the host stops and starts the phone and drives the watch through `WATCH_CONTROL`.
nonisolated final class WatchPrivateDataUITests: XCTestCase {
    private let server = ProcessInfo.processInfo.environment["WATCH_SERVER"] ?? "http://localhost:8790"
    private let shots = ProcessInfo.processInfo.environment["WATCH_SHOTS"] ?? "/tmp/pm-31m-shots"
    private let folder = ProcessInfo.processInfo.environment["WATCH_CONTROL"] ?? "/tmp/pm-31m-control"

    @MainActor func testPairedWatch() {
        let app = XCUIApplication()
        app.launchArguments = ["-watch-server", server, "-watch-tile-manifest", "\(server)/tiles/raster/manifest",
                               "-watch-typed-email", "magellan@parchment.test", "-watch-typed-code", "12345678"]
        if let screen = ProcessInfo.processInfo.environment["WATCH_SCREEN"] { app.launchArguments += ["-watch-screen", screen] }
        app.launch()
        WatchControl(app: app, folder: folder, shots: shots).run()
    }
}
