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
