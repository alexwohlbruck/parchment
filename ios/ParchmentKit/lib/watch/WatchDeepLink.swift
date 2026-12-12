import Foundation

/// Where a tap on a watch complication, control or Live Activity opens the watch app (31g, 31h).
public nonisolated enum WatchDeepLink: Equatable, Sendable {
    case nearby
    case home
    case leaveBy
    case guidance

    public var url: URL {
        switch self {
        case .nearby: AppLinks.path("/watch/nearby")
        case .home: AppLinks.path("/watch/home")
        case .leaveBy: AppLinks.path("/watch/leave-by")
        case .guidance: AppLinks.navigate
        }
    }

    /// The watch's own links, and the phone's Live Activity links: guidance's, and a departure's stop page, which on
    /// the wrist opens Nearby.
    public init?(_ url: URL) {
        guard url.scheme == AppLinks.scheme else { return nil }
        let host = url.host() ?? ""
        let path = host.isEmpty ? url.path() : "/\(host)\(url.path())"
        switch path {
        case "/watch/nearby": self = .nearby
        case "/watch/home": self = .home
        case "/watch/leave-by": self = .leaveBy
        case "/navigate": self = .guidance
        case let path where path.hasPrefix("/place/"): self = .nearby
        default: return nil
        }
    }
}
