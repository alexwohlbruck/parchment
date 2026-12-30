import Foundation
import ParchmentKit

/// Names a session's device as the web's `SessionList.vue` does: `<OS> · <client>` from its user agent.
/// The rules follow `ua-parser-js` for the browsers and systems people sign in from.
nonisolated enum SessionLabel {
    struct Parts: Equatable {
        var os: String?
        var client: String?
    }

    /// A paired watch's name ("Apple Watch"); nil for any other session.
    static func watchName(platform: String?) -> String? {
        switch platform {
        case "watchos": t("watch.sessions.appleWatch")
        case "wearos": t("watch.sessions.wearOs")
        default: nil
        }
    }

    /// A paired watch's session, `<watch> · <model>`, as the web's `sessionDeviceLabel`.
    static func watchLabel(platform: String?, model: String?) -> String? {
        watchName(platform: platform).map { [$0, model ?? "Parchment"].joined(separator: " · ") }
    }

    /// The SF Symbol for the kind of device a session is on.
    static func symbol(platform: String?, userAgent: String?) -> String {
        if watchName(platform: platform) != nil { return "applewatch" }
        switch parse(userAgent).os {
        case "iOS", "Android": return "iphone"
        case "Mac OS": return "laptopcomputer"
        case "Windows", "Chromium OS", "Ubuntu", "Linux": return "desktopcomputer"
        default: return "globe"
        }
    }

    static func label(_ userAgent: String?) -> String? {
        let parts = parse(userAgent)
        let label = [parts.os, parts.client].compactMap { $0 }.joined(separator: " · ")
        return label.isEmpty ? nil : label
    }

    static func parse(_ userAgent: String?) -> Parts {
        guard let ua = userAgent, !ua.isEmpty else { return Parts() }
        if let app = appParts(ua) { return app }
        return Parts(os: first(osRules, in: ua), client: first(browserRules, in: ua))
    }

    /// The apps' own `Parchment/<version> (<OS> <version>; <model>)`, as the web's `sessionDevice`.
    private static func appParts(_ ua: String) -> Parts? {
        guard let match = ua.firstMatch(of: /^Parchment\/\S+ \((iOS|Android)\b/) else { return nil }
        return Parts(os: String(match.1), client: "Parchment")
    }

    private typealias Rule = (pattern: String, name: String)

    private static let osRules: [Rule] = [
        (#"Windows (NT|Phone)"#, "Windows"),
        (#"(iPhone|iPad|iPod).*? OS [\d_]+ like Mac OS X"#, "iOS"),
        (#"CrOS"#, "Chromium OS"),
        (#"Mac OS X|Macintosh"#, "Mac OS"),
        (#"Android"#, "Android"),
        (#"Ubuntu"#, "Ubuntu"),
        (#"Linux"#, "Linux"),
    ]

    private static let browserRules: [Rule] = [
        (#"OPR/|Opera"#, "Opera"),
        (#"Edg(e|A|iOS)?/"#, "Edge"),
        (#"SamsungBrowser/"#, "Samsung Internet"),
        (#"CriOS/"#, "Chrome"),
        (#"FxiOS/|Firefox/"#, "Firefox"),
        (#"Chrome/[\d.]+ Mobile"#, "Chrome"),
        (#"Chrome/"#, "Chrome"),
        (#"Version/[\d.]+.*Mobile/.*Safari/"#, "Mobile Safari"),
        (#"Version/[\d.]+.*Safari/"#, "Safari"),
    ]

    private static func first(_ rules: [Rule], in ua: String) -> String? {
        rules.first { ua.range(of: $0.pattern, options: .regularExpression) != nil }?.name
    }
}
