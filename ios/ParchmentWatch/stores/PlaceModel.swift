import Foundation
import Observation
import ParchmentKit

/// One place page (31o): the row's name at once, then the details with the watch's own session.
@Observable
final class PlaceModel {
    let ref: WatchPlaceRef
    private(set) var details: WatchPlaceDetails?
    private(set) var loading = true

    init(ref: WatchPlaceRef) {
        self.ref = ref
    }

    var page: WatchPlacePage { WatchPlacePage.make(ref, details: details) }

    /// What *Save* would file, nil with nothing to save it by.
    var saveFields: [String: JSONValue]? { WatchPlaceSave.fields(ref, details: details) }

    func load(api: ApiClient) async {
        defer { loading = false }
        #if DEBUG
        if LaunchFixture.name != nil { return details = WatchFixture.placeDetails(ref) }
        #endif
        details = try? await WatchPlaceService.details(ref, api: api)
    }

    /// Files the place and refetches the Library, so home and the collections show it.
    func save(to target: WatchSaveTarget, api: ApiClient) async -> Bool {
        guard let fields = saveFields else { return false }
        #if DEBUG
        if LaunchFixture.name != nil { return true }
        #endif
        do {
            try await WatchPlaceService.save(fields, to: target, api: api)
            await WatchContextStore.shared.refresh(api: api)
            return true
        } catch {
            return false
        }
    }
}
