import Foundation

/// Names a new offline area after what covers its centre, on the phone and the watch alike (`OfflineAreaName`).
public enum OfflineAreaNamer {
    private struct Containers: Decodable {
        struct Data: Decodable {
            struct Value: Decodable { var parents: [LenientElement<Parent>]? }
            var value: Value?
        }

        struct Parent: Decodable { var name: String; var placeType: String? }

        var data: Data?
    }

    private struct Reverse: Decodable {
        struct Place: Decodable {
            struct Value: Decodable { var value: Parts? }
            struct Parts: Decodable { var locality, neighborhood, region: String? }
            var address: Value?
        }

        var results: [LenientElement<Place>]
    }

    /// The default name when neither lookup answers within `timeout`.
    public static func name(at point: Coordinates, api: ApiClient, taken: [String], savedAt: Date = Date(),
                            timeout: TimeInterval = 4, locale: Locale = .current) async -> String {
        let query = ["lat": String(format: "%.6f", point.lat), "lng": String(format: "%.6f", point.lng)]
        let containers = Task { () -> Containers? in
            try? await api.get("/places/widgets/related_places", query: query.merging(["strategy": "parent"]) { $1 }, timeout: timeout)
        }
        let reverse = Task { () -> Reverse? in
            try? await api.get("/geocoding/reverse", query: query.merging(["limit": "1"]) { $1 }, timeout: timeout)
        }
        let parents = await containers.value?.data?.value?.parents?.compactMap(\.value) ?? []
        let address = await reverse.value?.results.compactMap(\.value).first?.address?.value
        let name = OfflineAreaName.pick(containers: parents.map { .init(name: $0.name, placeType: $0.placeType) },
                                        neighborhood: address?.neighborhood, locality: address?.locality, region: address?.region)
            ?? t("offlineMaps.new.defaultName")
        return OfflineAreaName.unique(name, among: taken, dated: savedAt.formatted(.dateTime.month(.abbreviated).day().locale(locale)))
    }
}
