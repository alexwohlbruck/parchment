import Foundation
import ParchmentKit

enum PasskeyDomain {
    /// The relying parties in the app's `webcredentials` entitlement, by the server that verifies them.
    private nonisolated static let linked: [URL: String] = [
        ServerPreset.production.url: "map.parchment.app",
    ]

    /// The relying party for passkeys on this server, or nil when the app isn't linked to its domain.
    nonisolated static func relyingParty(for server: URL) -> String? {
        linked[server]
    }
}
