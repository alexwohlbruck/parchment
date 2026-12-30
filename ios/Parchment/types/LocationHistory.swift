import Foundation
import ParchmentKit

// Mirrors server/src/types/location-history.types.ts. Distances in metres, durations in seconds, times ISO 8601.

nonisolated struct LocationHistoryStop: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var name: String?
    var coordinate: Coordinates
    var startTime: String
    var endTime: String
    var duration: Double
    var category: String?
    /// The user's saved place the stay was at.
    var bookmarkId: String?
}

nonisolated struct LocationHistorySegment: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var mode: String
    var startTime: String
    var endTime: String
    var duration: Double
    var distance: Double
    var geometry: [Coordinates]
    var fromStopId: String?
    var toStopId: String?
    /// The lines ridden, when the server matched the trip to a scheduled ride.
    var transitLegs: [LocationHistoryTransitLeg]?
    /// Where a `flight` took off and landed.
    var flight: LocationHistoryFlight?

    init(id: String, mode: String, startTime: String, endTime: String, duration: Double, distance: Double, geometry: [Coordinates],
         fromStopId: String? = nil, toStopId: String? = nil, transitLegs: [LocationHistoryTransitLeg]? = nil,
         flight: LocationHistoryFlight? = nil) {
        self.id = id
        self.mode = mode
        self.startTime = startTime
        self.endTime = endTime
        self.duration = duration
        self.distance = distance
        self.geometry = geometry
        self.fromStopId = fromStopId
        self.toStopId = toStopId
        self.transitLegs = transitLegs
        self.flight = flight
    }

    private enum CodingKeys: String, CodingKey {
        case id, mode, startTime, endTime, duration, distance, geometry, fromStopId, toStopId, transitLegs, flight
    }

    /// A leg that doesn't read is dropped rather than failing the trip.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        mode = try c.decode(String.self, forKey: .mode)
        startTime = try c.decode(String.self, forKey: .startTime)
        endTime = try c.decode(String.self, forKey: .endTime)
        duration = try c.decode(Double.self, forKey: .duration)
        distance = try c.decode(Double.self, forKey: .distance)
        geometry = try c.decode([Coordinates].self, forKey: .geometry)
        fromStopId = try c.decodeIfPresent(String.self, forKey: .fromStopId)
        toStopId = try c.decodeIfPresent(String.self, forKey: .toStopId)
        let legs = try? c.decodeIfPresent([JSONValue].self, forKey: .transitLegs)
        transitLegs = legs?.compactMap { json in
            (try? JSONEncoder().encode(json)).flatMap { try? JSONDecoder().decode(LocationHistoryTransitLeg.self, from: $0) }
        }
        flight = try? c.decodeIfPresent(LocationHistoryFlight.self, forKey: .flight)
    }
}

/// An airport, or the city when no airport is near.
nonisolated struct LocationHistoryFlightEnd: Codable, Sendable, Equatable {
    var name: String
    /// IATA code, else ICAO; nil for a city.
    var code: String?
}

nonisolated struct LocationHistoryFlight: Codable, Sendable, Equatable {
    var from: LocationHistoryFlightEnd?
    var to: LocationHistoryFlightEnd?
}

nonisolated struct LocationHistoryTransitLine: Codable, Sendable, Equatable {
    /// The route's short name ("R"), else its long name.
    var name: String
    /// GTFS hex, without `#`.
    var color: String?
    var textColor: String?
    var routeType: String?
}

nonisolated struct LocationHistoryStation: Codable, Sendable, Equatable {
    var name: String
    var coordinate: Coordinates
}

nonisolated struct LocationHistoryTransitLeg: Codable, Sendable, Equatable {
    var line: LocationHistoryTransitLine
    var from: LocationHistoryStation
    var to: LocationHistoryStation
    var startTime: String
    var endTime: String
    var geometry: [Coordinates]
}

nonisolated enum LocationHistoryEntry: Sendable, Equatable, Identifiable {
    case stop(LocationHistoryStop)
    case segment(LocationHistorySegment)

    var id: String {
        switch self {
        case .stop(let stop): "stop:\(stop.id)"
        case .segment(let segment): "segment:\(segment.id)"
        }
    }

    var startTime: String {
        switch self {
        case .stop(let stop): stop.startTime
        case .segment(let segment): segment.startTime
        }
    }
}

nonisolated struct LocationHistoryDailyStats: Codable, Sendable, Equatable {
    /// `YYYY-MM-DD`, in the zone the request named.
    var date: String
    var distance: Double
    var duration: Double
}

nonisolated struct LocationHistory: Decodable, Sendable, Equatable {
    var entries: [LocationHistoryEntry]
    var dailyStats: [LocationHistoryDailyStats]

    init(entries: [LocationHistoryEntry], dailyStats: [LocationHistoryDailyStats]) {
        self.entries = entries
        self.dailyStats = dailyStats
    }

    private enum CodingKeys: String, CodingKey { case entries, dailyStats }

    /// Skips an entry whose `type` isn't known, or that doesn't read, rather than failing the whole range.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let raw = (try? c.decode([JSONValue].self, forKey: .entries)) ?? []
        entries = raw.compactMap(Self.entry)
        dailyStats = (try? c.decode([LocationHistoryDailyStats].self, forKey: .dailyStats)) ?? []
    }

    private static func entry(_ json: JSONValue) -> LocationHistoryEntry? {
        guard let data = try? JSONEncoder().encode(json) else { return nil }
        switch json["type"]?.stringValue {
        case "stop": return (try? JSONDecoder().decode(LocationHistoryStop.self, from: data)).map(LocationHistoryEntry.stop)
        case "segment": return (try? JSONDecoder().decode(LocationHistorySegment.self, from: data)).map(LocationHistoryEntry.segment)
        default: return nil
        }
    }
}

nonisolated struct PlaceVisitSummary: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var startTime: String
    var endTime: String
    var duration: Double?
}

nonisolated struct PlaceVisitHistory: Codable, Sendable, Equatable {
    var totalVisits: Int
    var lastVisit: String?
    var firstVisit: String?
    var totalDuration: Double
    var recentVisits: [PlaceVisitSummary]
}
