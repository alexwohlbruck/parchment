import Foundation
import ParchmentKit

/// `resolveSpecBounds`: the area a source covers, fetching its GeoJSON or TileJSON when it has to. Never throws; nil
/// means the camera stays put.
struct LayerBoundsService {
    static let shared = LayerBoundsService()

    var session: URLSession = .shared

    func bounds(_ spec: [String: JSONValue]) async -> PlaceGeometry.Bounds? {
        switch LayerBounds.resolve(spec) {
        case .known(let bounds): return bounds
        case .geoJson(let url): return await json(url).flatMap(LayerBounds.ofGeoJson)
        case .tileJson(let url): return LayerBounds.fromBbox(await json(url)?["bounds"]?.arrayValue?.compactMap(\.numberValue))
        }
    }

    private func json(_ url: URL) async -> JSONValue? {
        guard let (data, response) = try? await session.data(from: url), (response as? HTTPURLResponse)?.statusCode ?? 200 < 300 else { return nil }
        return try? JSONDecoder().decode(JSONValue.self, from: data)
    }
}
