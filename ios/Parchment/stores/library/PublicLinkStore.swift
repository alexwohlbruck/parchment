import Foundation
import Observation

/// What an open public link shows on the map, outside any account, and which server it came from. Memory only.
@Observable
final class PublicLinkStore {
    static let shared = PublicLinkStore()

    /// A shared collection's places, drawn as the open collection's markers.
    var collectionMarkers: [Bookmark] = []
    /// The host of the universal link that opened the view, nil for an in-app or `--url` path.
    @ObservationIgnored var originHost: String?

    /// The server to ask: Production for its web origin, the selected server otherwise; nil for a domain the app
    /// doesn't claim.
    var server: URL? { PublicLinks.server(forWebOrigin: originHost, selected: ServerStore.shared.selected) }
}
