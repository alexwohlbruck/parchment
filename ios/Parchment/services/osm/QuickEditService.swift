import Foundation
import ParchmentKit

/// `quick-edit.service.ts`: presets, the live element, duplicates and the edit itself.
@MainActor
final class QuickEditService {
    static let shared = QuickEditService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func searchPresets(_ query: String, geometry: String?) async throws -> PresetSearchResults {
        var params = ["q": query]
        params["geometry"] = geometry
        return try await api.get("osm/presets/search", query: params)
    }

    func preset(_ id: String) async throws -> EditablePreset {
        try await api.get("osm/presets/\(id)")
    }

    func element(_ type: OsmElementType, _ id: Int) async throws -> OsmElementResponse {
        try await api.get("osm/element/\(type.rawValue)/\(id)")
    }

    func duplicates(lat: Double, lng: Double, presetId: String) async -> [DuplicateCandidate] {
        #if DEBUG
        if LaunchOptions.osmFixture { return OsmFixture.duplicates }
        #endif
        struct Results: Decodable { var results: [DuplicateCandidate] }
        let results: Results? = try? await api.get("osm/duplicates", query: ["lat": String(lat), "lng": String(lng), "presetId": presetId])
        return results?.results ?? []
    }

    /// The user's pending edit of this element, whose tags replace the live ones.
    func pendingEdit(_ type: OsmElementType, _ id: Int) async -> OsmEdit? {
        #if DEBUG
        if LaunchOptions.osmFixture { return nil }
        #endif
        struct Edits: Decodable { var edits: [OsmEdit] }
        let edits: Edits? = try? await api.get("osm/edits", query: ["osmType": type.rawValue, "osmId": String(id)])
        return edits?.edits.first
    }

    /// A place found on the web (`?place=`), for the tags and type it would be added with.
    func webPlace(_ placeId: String) async -> Place? {
        guard let slash = placeId.firstIndex(of: "/"), slash > placeId.startIndex else { return nil }
        let route = AppRoute.placeProvider(provider: String(placeId[..<slash]), placeId: String(placeId[placeId.index(after: slash)...]))
        return try? await PlaceService.shared.details(for: route)
    }

    /// `POST /osm/tags/upgrades`: deprecated tags replaced, implied tags added, and a chain's tags when the name matches one.
    func tagUpgrades(_ tags: [String: String]) async throws -> TagUpgrade {
        struct Body: Encodable { var tags: [String: String] }
        return try await api.post("osm/tags/upgrades", body: Body(tags: tags))
    }

    func submit(_ input: SubmitEditInput) async throws -> SubmitEditResult {
        #if DEBUG
        if LaunchOptions.osmFixture { return OsmFixture.submitted(input) }
        #endif
        return try await api.post("osm/edits", body: input)
    }
}
