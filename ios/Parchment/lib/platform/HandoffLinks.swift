import Foundation
import ParchmentKit

/// The web page a Mac or iPad continues at: place, directions and canvas pages on the server's web origin.
enum HandoffLinks {
    static let activityType = "app.parchment.page"

    static func webpageURL(for route: AppRoute, server: URL) -> URL? {
        switch route {
        case .place, .placeProvider, .placeLocation, .placeCoords, .directions, .canvasEditor: break
        default: return nil
        }
        return URL(string: RouteParser.path(for: route), relativeTo: ServerPreset.webOrigin(for: server))?.absoluteURL
    }
}
