import Foundation
import ParchmentKit

/// Names a saved area as the phone names one: its town or neighbourhood, else *Saved area*.
enum OfflineAreaNames {
    static let timeout: TimeInterval = 4

    private struct Reverse: Decodable {
        struct Place: Decodable {
            struct Value: Decodable { var value: Parts? }
            struct Parts: Decodable { var locality, neighborhood, region: String? }
            var address: Value?
        }

        var results: [LenientElement<Place>]
    }

    static func name(at point: Coordinates, api: ApiClient) async -> String {
        let query = ["lat": String(point.lat), "lng": String(point.lng), "limit": "1"]
        let reverse: Reverse? = try? await api.get("/geocoding/reverse", query: query, timeout: timeout)
        let parts = reverse?.results.compactMap(\.value).first?.address?.value
        return [parts?.locality, parts?.neighborhood, parts?.region].compactMap { $0?.nilIfEmpty }.first ?? t("offlineMaps.new.defaultName")
    }
}
