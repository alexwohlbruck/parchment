import Foundation

/// A window opened on one page, by "Open in New Window" or by dragging an item out into its own window.
enum WindowActivity {
    static let type = "app.parchment.window"
    private static let pathKey = "path"

    static func make(path: String) -> NSUserActivity {
        let activity = NSUserActivity(activityType: type)
        activity.userInfo = [pathKey: path]
        activity.targetContentIdentifier = path
        return activity
    }

    static func path(_ activity: NSUserActivity) -> String? {
        guard activity.activityType == type else { return nil }
        return activity.userInfo?[pathKey] as? String
    }
}

/// A window's camera as its scene storage keeps it.
enum WindowCamera {
    static func encode(_ camera: MapCamera) -> String {
        (try? JSONEncoder().encode(camera)).flatMap { String(data: $0, encoding: .utf8) } ?? ""
    }

    static func decode(_ text: String) -> MapCamera? {
        guard !text.isEmpty else { return nil }
        return try? JSONDecoder().decode(MapCamera.self, from: Data(text.utf8))
    }
}
