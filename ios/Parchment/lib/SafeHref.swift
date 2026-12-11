import Foundation

/// Port of `web/src/lib/safe-href.ts`: a link target only for an absolute URL with a known-safe scheme.
nonisolated enum SafeHref {
    private static let schemes: Set<String> = ["http", "https", "mailto", "tel"]

    static func url(_ value: String?) -> URL? {
        guard let value, let url = URL(string: value), let scheme = url.scheme?.lowercased(), schemes.contains(scheme)
        else { return nil }
        if scheme.hasPrefix("http") && url.host() == nil { return nil }
        return url
    }
}
