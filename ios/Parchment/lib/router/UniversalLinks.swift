import Foundation
import ParchmentKit

/// The web app's paths the app opens in place of the browser. Mirrors the `components` of
/// `web/public/.well-known/apple-app-site-association`; sign-in, OAuth and assets stay in the browser.
nonisolated enum UniversalLinks {
    static let sections: Set<String> = [
        "place", "directions", "navigate", "search", "transit", "library", "routes", "canvases", "timeline", "trackers",
        "friends", "lookout", "layers", "ask", "street", "offline-maps", "dashboard", "location", "note", "dir", "settings",
        "edit", "link",
    ]

    /// The path and query a link on a known web origin opens; nil for another domain or a path the browser keeps.
    static func path(_ url: URL) -> String? {
        guard url.scheme == "https", let host = url.host(), ServerPreset.allCases.contains(where: { $0.webOrigin.host() == host }),
              let components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        else { return nil }
        let section = url.path().split(separator: "/").first.map(String.init)
        guard section == nil || sections.contains(section!) || section!.hasPrefix("@") else { return nil }
        let path = components.percentEncodedPath.isEmpty ? "/" : components.percentEncodedPath
        return components.percentEncodedQuery.map { "\(path)?\($0)" } ?? path
    }
}
