import Foundation
import ParchmentKit

/// Port of `timeline.service.ts`: location history read through our server, which forwards the Dawarich credentials
/// in memory and keeps nothing.
protocol LocationHistoryFetching {
    func history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials) async throws -> LocationHistory
    func placeVisits(_ request: PlaceVisitRequest, credentials: DawarichCredentials) async throws -> PlaceVisitHistory
}

nonisolated struct PlaceVisitRequest: Equatable, Hashable, Sendable {
    var center: Coordinates
    var bounds: PlaceGeometry.Bounds?
    var recentLimit: Int? = 100

    var query: [String: String] {
        var query = ["lat": String(center.lat), "lng": String(center.lng)]
        if let bounds {
            query["minLat"] = String(bounds.minLat)
            query["minLng"] = String(bounds.minLng)
            query["maxLat"] = String(bounds.maxLat)
            query["maxLng"] = String(bounds.maxLng)
        }
        if let recentLimit { query["recentLimit"] = String(recentLimit) }
        return query
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(center.lat)
        hasher.combine(center.lng)
        hasher.combine(recentLimit)
    }
}

final class TimelineService: LocationHistoryFetching {
    static let shared = TimelineService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials) async throws -> LocationHistory {
        try await api.get("location-history", query: [
            "start": ISODate.format(range.start), "end": ISODate.format(range.end), "timezone": timezone,
            "statsStart": ISODate.format(stats.start), "statsEnd": ISODate.format(stats.end),
        ], headers: credentials.headers)
    }

    func placeVisits(_ request: PlaceVisitRequest, credentials: DawarichCredentials) async throws -> PlaceVisitHistory {
        try await api.get("location-history/place", query: request.query, headers: credentials.headers)
    }
}
