#if DEBUG
import Foundation
import ParchmentKit

/// Launch arguments that open the app in a given state, for screenshots. Debug builds only.
enum LaunchOptions {
    /// A web path to open, e.g. `/place/node/1`.
    static var url: String? { UserDefaults.standard.string(forKey: "url") }
    /// `ax5` runs the app at the largest accessibility text size, for the audit and screenshots.
    static var dynamicType: String? { UserDefaults.standard.string(forKey: "dynamic-type") }
    static var route: String? { UserDefaults.standard.string(forKey: "route") }
    /// Web paths, `|`-separated, each opened in a window of its own beside the first.
    static var windows: [String] { UserDefaults.standard.string(forKey: "windows")?.split(separator: "|").map(String.init) ?? [] }
    /// `-placement-input pointer` reports every touch as a mouse or trackpad, so tap placement can be seen on a simulator.
    static var placementInput: PlacementMode.Input? {
        UserDefaults.standard.string(forKey: "placement-input") == "pointer" ? .pointer : nil
    }
    static var sheet: String? { UserDefaults.standard.string(forKey: "sheet") }
    /// Opens About on a page: `home`, `end` (scrolled to the bottom), `contributors` or `open-source`.
    static var about: String? { UserDefaults.standard.string(forKey: "about") }
    /// Focuses the dashboard's search field and types this, for the suggestion screenshots.
    static var search: String? { UserDefaults.standard.string(forKey: "search") }
    static var sessionToken: String? { UserDefaults.standard.string(forKey: "session-token") }
    /// The native test server's stand-in for Mapillary's Graph API, e.g. `http://localhost:8790/__mapillary/graph`.
    static var mapillaryGraph: URL? { UserDefaults.standard.string(forKey: "mapillary-graph").flatMap(URL.init(string:)) }
    /// A GPX, KML or KMZ file the Routes tab opens as if just picked, for the import confirmation's screenshots.
    static var routeImport: String? { UserDefaults.standard.string(forKey: "route-import") }
    /// A hex seed held for this launch with no server check, so library writes seal against a stand-in server.
    static var fixtureSeed: Data? {
        guard let hex = UserDefaults.standard.string(forKey: "fixture-seed"), hex.count == 64 else { return nil }
        return Data((0..<32).compactMap { UInt8(hex.dropFirst($0 * 2).prefix(2), radix: 16) })
    }
    /// Opens onboarding on this step (`welcome`, `profile`, `theme`, `recovery-key`, `passkey`, `openstreetmap`), whatever
    /// the server says (28a screenshots).
    static var onboarding: String? { UserDefaults.standard.string(forKey: "onboarding") }
    /// An image file to open in the avatar cropper, as if just picked.
    static var avatarCrop: String? { UserDefaults.standard.string(forKey: "avatar-crop") }
    /// Opens the command palette: `open`, or a command's id to start on its arguments (24f screenshots).
    static var palette: String? { UserDefaults.standard.string(forKey: "palette") }
    /// Text typed into the palette.
    static var paletteQuery: String? { UserDefaults.standard.string(forKey: "palette-query") }
    /// Text typed into the Settings search.
    static var settingsSearch: String? { UserDefaults.standard.string(forKey: "settings-search") }
    /// `lat,lng,zoom[,bearing,pitch]`.
    static var camera: MapCamera? { UserDefaults.standard.string(forKey: "camera").flatMap(MapCamera.init(argument:)) }
    /// Animates the pitch between 0 and 30 and back, to watch the plan view hand over to the perspective camera.
    static var pitchCycle: Bool { UserDefaults.standard.bool(forKey: "pitch-cycle") }
    /// `off` launches with 3D terrain off; `cycle` turns it off and on every 4 seconds.
    static var terrain: String? { UserDefaults.standard.string(forKey: "terrain") }
    /// `off` launches with 3D objects off; `cycle` turns them off and on every 4 seconds.
    static var objects: String? { UserDefaults.standard.string(forKey: "objects") }
    /// Timeline and place visits answer from fixture data, with no tracker or request.
    static var timelineFixture: Bool { UserDefaults.standard.bool(forKey: "timeline-fixture") }
    /// The dashboard tiles' statuses from a scenario: `busy`, `settled` or `failed` (30).
    static var tileStatusFixture: String? { UserDefaults.standard.string(forKey: "tile-status-fixture") }
    /// Friends, invitations, locations and shares from fixture data, with no request (20, 22).
    static var friendsFixture: Bool { UserDefaults.standard.bool(forKey: "friends-fixture") }
    /// A fixture admin holding every permission, with users, roles, integrations and keys from `AdminFixture` (11c).
    static var adminFixture: Bool { UserDefaults.standard.bool(forKey: "admin-fixture") }
    /// Opens a settings editor once its page loads: `new-key`, `invite`, `edit`, `create` or `editor:<integration id>`.
    static var settingsSheet: String? { UserDefaults.standard.string(forKey: "settings-sheet") }

    /// Waits out the settings push, which drops a sheet presented during it.
    static func settle() async { try? await Task.sleep(for: .milliseconds(800)) }
    /// Opens Lookout on this tab: `friends`, `devices`, `trackers` or `invitations`.
    static var lookoutTab: String? { UserDefaults.standard.string(forKey: "lookout-tab") }
    /// With the friends fixture, the Devices tab's state: `secondary` (this phone isn't primary) or `no-primary`.
    static var devicesFixture: String? { UserDefaults.standard.string(forKey: "devices-fixture") }
    /// With the friends fixture, a friend detail shows "Updating…" as if a request were in flight.
    static var requestFixture: Bool { UserDefaults.standard.bool(forKey: "request-fixture") }
    /// The value after `<name>:` in `expand`, such as `preset:amenity/cafe` (26 screenshots).
    static func expandValue(_ name: String) -> String? {
        expand?.split(separator: ",").first { $0.hasPrefix("\(name):") }.map { String($0.dropFirst(name.count + 1)) }
    }
    /// Acts as if Low Power Mode were on, which the simulator can't switch (25). `-power-saver extreme` sets the level.
    static var lowPowerMode: Bool { UserDefaults.standard.bool(forKey: "low-power-mode") }
    /// Opens the weather details once the first reading arrives (25).
    static var weatherDetails: Bool { UserDefaults.standard.bool(forKey: "weather-details") }
    /// Logs the engine's frame times and draw calls once a second under `ParchmentFrames`.
    /// `name.png`: renders each window into the app's temporary directory after 8 s and logs the paths, for screenshots
    /// where the screen can't be captured (a locked Mac, 24g).
    static var windowSnapshot: String? { UserDefaults.standard.string(forKey: "window-snapshot") }
    /// Logs each wheel and trackpad zoom event's translation under `ParchmentScroll`, to tune the wheel's step.
    static var scrollLog: Bool { UserDefaults.standard.bool(forKey: "scroll-log") }
    static var frameStats: Bool { UserDefaults.standard.string(forKey: "frame-stats") == "on" }
    /// `-antialias <samples>` overrides the render tier's MSAA, for side-by-side captures.
    static var antialias: UInt? { UserDefaults.standard.string(forKey: "antialias").flatMap { UInt($0) } }
    /// The OpenStreetMap account reads as connected, and note and quick edit writes answer locally without a request (26).
    static var osmFixture: Bool { UserDefaults.standard.bool(forKey: "osm-fixture") }
    /// Holds live markers' pulses at their first frame, for screenshots.
    static var freezeMotion: Bool { UserDefaults.standard.bool(forKey: "freeze-motion") }
    /// Writes a sample App Group snapshot on production's public endpoints, for the widget screenshots (23).
    static var platformFixture: Bool { UserDefaults.standard.bool(forKey: "platform-fixture") }
    /// Sends the Apple Watch a fixed context and guidance state, e.g. `home` or `guidance-walk` (31).
    static var watchFixture: String? { UserDefaults.standard.string(forKey: "watch-fixture") }
    /// Starts a sample Live Activity: `drive`, `transit-waiting`, `transit-waiting-rail`, `transit-riding`, `departure` or `departure-rail` (23b).
    static var activityPreview: String? { UserDefaults.standard.string(forKey: "activity-preview") }
    /// The dashboard's frequents row shows the first n of `FrequentsFixture`, with no account.
    static var frequentsFixture: Int? { UserDefaults.standard.object(forKey: "frequents-fixture").map { _ in UserDefaults.standard.integer(forKey: "frequents-fixture") } }
    /// The CarPlay app opens its route preview to `lat,lng,name` once it connects (14h screenshots).
    static var carDestination: (Coordinates, String)? {
        guard let parts = UserDefaults.standard.string(forKey: "car-destination")?.split(separator: ",", maxSplits: 2), parts.count == 3,
              let lat = Double(parts[0]), let lng = Double(parts[1]) else { return nil }
        return (Coordinates(lat: lat, lng: lng), String(parts[2]))
    }
    /// With `car-destination`, starts its first route once the preview shows.
    static var carStart: Bool { UserDefaults.standard.bool(forKey: "car-start") }
    private static var used: Set<String> = []

    /// True after the first ask, so a launch action runs once.
    static func consumed(_ action: String) -> Bool {
        !used.insert(action).inserted
    }
    /// Replays guidance along the route at this many times real speed, fed straight to the engine (`--simulate`).
    static var simulate: Double? { UserDefaults.standard.object(forKey: "simulate").map { _ in max(1, UserDefaults.standard.double(forKey: "simulate")) } }
    /// Shows the Day & night layer for that launch.
    static var dayNight: Bool { UserDefaults.standard.bool(forKey: "daynight") }
    /// Opens the layer selector on this tab: `map`, `collections` or `canvases`.
    static var layers: String? { UserDefaults.standard.string(forKey: "layers") }
    /// A row to open expanded: a layer selector group id, `address` and `hours` on a place, or `leg:<index>` and `turns` on
    /// a trip, `completed` on a live timeline; `time:<stop>`, `preferences` or `focus:<stop>` in Directions (comma-separated).
    static var expand: String? { UserDefaults.standard.string(forKey: "expand") }
    /// Colours an open trip by this profile: `stress`, `infrastructure`, `surface` or `incline`.
    static var colorBy: String? { UserDefaults.standard.string(forKey: "color-by") }
    /// Shows the layer selector rows the app can't draw yet.
    static var allLayers: Bool { UserDefaults.standard.bool(forKey: "all-layers") }
    /// Prints the realtime socket's state changes and frames.
    static var realtimeLog: Bool { UserDefaults.standard.bool(forKey: "realtime-log") }
    /// Registers a realtime owner that throws, for the isolation check.
    static var realtimeThrowingHandler: Bool { UserDefaults.standard.bool(forKey: "realtime-throwing-handler") }
    /// Registers the `debug:echo` queued write.
    static var debugMutations: Bool { UserDefaults.standard.bool(forKey: "debug-mutations") }
    /// Queues this many `debug:echo` writes when the account opens.
    static var debugEnqueue: Int { UserDefaults.standard.integer(forKey: "debug-enqueue") }
    /// Fixes the clock the sun's shadows follow, as an ISO 8601 date and time, e.g. `2026-06-15T14:00:00-04:00`.
    static var time: Date? { UserDefaults.standard.string(forKey: "time").flatMap { try? Date($0, strategy: .iso8601) } }
    /// Opens the map's Dropped Pin card at `lat,lng`, since a long press can't be scripted reliably.
    static var contextMenu: Coordinates? {
        guard let parts = UserDefaults.standard.string(forKey: "context-menu")?.split(separator: ",").compactMap({ Double($0) }),
              parts.count == 2
        else { return nil }
        return Coordinates(lat: parts[0], lng: parts[1])
    }
    /// Opens a map tool, since the map menu can't be scripted reliably: `measure`, `radius` or `isochrone`.
    static var mapTool: MapToolsStore.Tool? {
        switch UserDefaults.standard.string(forKey: "map-tool") {
        case "measure": .measure
        case "radius": .radius
        case "isochrone": .isochrone
        default: nil
        }
    }
    /// Points the open tool taps, `lat,lng;lat,lng;…`.
    static var mapToolPoints: [Coordinates] {
        (UserDefaults.standard.string(forKey: "points") ?? "").split(separator: ";").compactMap { pair in
            let parts = pair.split(separator: ",").compactMap { Double($0) }
            return parts.count == 2 ? Coordinates(lat: parts[0], lng: parts[1]) : nil
        }
    }
    /// Stands in for the compass, which the simulator lacks: `degrees,accuracy`.
    static var heading: (degrees: Double, accuracy: Double)? {
        guard let parts = UserDefaults.standard.string(forKey: "heading")?.split(separator: ",").compactMap({ Double($0) }),
              parts.count == 2
        else { return nil }
        return (parts[0], parts[1])
    }
    /// Fixes the map time at `day,minutes`, Monday being day 0.
    static var mapTime: (day: Int, minutes: Int)? {
        guard let parts = UserDefaults.standard.string(forKey: "map-time")?.split(separator: ",").compactMap({ Int($0) }),
              parts.count == 2
        else { return nil }
        return (parts[0], parts[1])
    }
}
#else
/// Release builds read no launch arguments; these are the defaults for the few options release code checks.
enum LaunchOptions {
    static let lookoutTab: String? = nil
    static let freezeMotion = false
}
#endif
