import Foundation
import ParchmentKit

/// The server's Ask contract (`server/src/types/ask.types.ts`).
nonisolated struct AskQuota: Codable, Equatable, Sendable {
    var used: Int
    var limit: Int
    var remaining: Int
    var resetsAt: String
}

nonisolated enum AskAccess: Equatable, Sendable, Decodable {
    case own
    /// `quota` is nil when the server's key has no monthly limit.
    case system(quota: AskQuota?)
    case notConfigured, notPermitted, turnedOff
    case quotaExceeded(limit: Int, resetsAt: String)

    private enum CodingKeys: String, CodingKey { case allowed, keySource, quota, reason, limit, resetsAt }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        if try container.decode(Bool.self, forKey: .allowed) {
            self = try container.decodeIfPresent(String.self, forKey: .keySource) == "own"
                ? .own : .system(quota: try container.decodeIfPresent(AskQuota.self, forKey: .quota))
            return
        }
        switch try container.decodeIfPresent(String.self, forKey: .reason) {
        case "not-permitted": self = .notPermitted
        case "turned-off": self = .turnedOff
        case "quota-exceeded":
            self = .quotaExceeded(limit: try container.decodeIfPresent(Int.self, forKey: .limit) ?? 0,
                                  resetsAt: try container.decodeIfPresent(String.self, forKey: .resetsAt) ?? "")
        default: self = .notConfigured
        }
    }

    var allowed: Bool {
        switch self {
        case .own, .system: true
        default: false
        }
    }
}

nonisolated struct AskCitation: Codable, Equatable, Sendable {
    var place: Place
    var reason: String
    var reviews: [AttributedValue<Review>]?
}

nonisolated struct AskSource: Codable, Equatable, Sendable {
    var url: String
    var title: String
}

nonisolated struct AskStep: Codable, Equatable, Sendable, Identifiable {
    enum Status: String, Codable, Sendable { case running, done, failed }
    var id: String
    var tool: String
    var label: String
    var detail: String?
    var status: Status
    var found: Int?
}

nonisolated struct AskTurn: Codable, Equatable, Sendable {
    var role: String
    var content: String
}

nonisolated struct AskPoint: Codable, Equatable, Sendable {
    var lat: Double
    var lng: Double
    var name: String?
}

nonisolated struct AskEndpoint: Codable, Equatable, Sendable {
    var lat: Double
    var lng: Double
    var name: String?
    /// The place a looked-up name resolved to.
    var placeId: String?
    /// The user's own position, shown as their current location.
    var here: Bool?
    /// A stop's stay, in minutes.
    var minutes: Int?
}

/// When a proposed trip leaves or must arrive.
nonisolated struct AskTripTime: Codable, Equatable, Sendable {
    /// `departAfter` or `arriveBy`.
    var mode: String
    var at: String
}

/// A trip the answer recommends (`trip` event, 19c).
nonisolated struct AskTrip: Decodable, Equatable, Sendable {
    var from: AskEndpoint
    var to: AskEndpoint
    /// `bikeshare`, `transit`, `walking`, `biking`, `driving` or `rideshare`.
    var kind: String
    var stops: [AskEndpoint]?
    var time: AskTripTime?
    var lines: [String]?
    /// The planner's answer the trip was written from, in the shape `POST /directions/` returns.
    var plan: JSONValue?
    var tripIndex: Int?
}

/// Directions' trips for the proposed trip, and which one it is; failed when none could be planned.
nonisolated enum AskTripPlan: Equatable, Sendable {
    case planning
    case planned(TripsResponse, tripId: String)
    case failed
}

/// A route or canvas a tool saved to the library.
nonisolated struct AskSaved: Equatable, Sendable {
    var id: String
    var name: String
}

/// One frame of `POST /ask`'s stream, by its `type`. Kinds this build doesn't draw are kept as `.unknown`.
nonisolated enum AskEvent: Equatable, Sendable, Decodable {
    case step(AskStep)
    case draft(id: String, place: Place?)
    case reach(IsochroneGeometry)
    case answer(text: String, places: [AskCitation], browse: QueryIntent?, followUps: [String]?, sources: [AskSource]?)
    case trip(AskTrip)
    case route(AskSaved)
    case canvas(AskSaved)
    case archived(kind: String, id: String, archived: Bool)
    case error(message: String)
    case done
    case unknown

    private enum CodingKeys: String, CodingKey { case type, id, place, geometry, text, places, browse, followUps, sources, message, name, kind, archived }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        switch try container.decode(String.self, forKey: .type) {
        case "step": self = .step(try AskStep(from: decoder))
        case "draft": self = .draft(id: try container.decode(String.self, forKey: .id), place: try container.decodeIfPresent(Place.self, forKey: .place))
        case "reach": self = .reach(try container.decode(IsochroneGeometry.self, forKey: .geometry))
        case "answer":
            self = .answer(text: try container.decodeIfPresent(String.self, forKey: .text) ?? "",
                           places: try container.decodeIfPresent([AskCitation].self, forKey: .places) ?? [],
                           browse: try? container.decodeIfPresent(QueryIntent.self, forKey: .browse),
                           followUps: try container.decodeIfPresent([String].self, forKey: .followUps),
                           sources: try container.decodeIfPresent([AskSource].self, forKey: .sources))
        case "trip": self = .trip(try AskTrip(from: decoder))
        case "route": self = .route(AskSaved(id: try container.decode(String.self, forKey: .id), name: try container.decodeIfPresent(String.self, forKey: .name) ?? ""))
        case "canvas": self = .canvas(AskSaved(id: try container.decode(String.self, forKey: .id), name: try container.decodeIfPresent(String.self, forKey: .name) ?? ""))
        case "archived":
            self = .archived(kind: try container.decode(String.self, forKey: .kind), id: try container.decode(String.self, forKey: .id),
                             archived: try container.decode(Bool.self, forKey: .archived))
        case "error": self = .error(message: try container.decodeIfPresent(String.self, forKey: .message) ?? "")
        case "done": self = .done
        default: self = .unknown
        }
    }
}

/// One question and what came back (`AskExchange`).
nonisolated struct AskExchange: Equatable, Sendable, Identifiable {
    enum Status: Equatable, Sendable { case running, done, error }

    var id = UUID()
    var question: String
    var skill: String?
    var placeId: String?
    var point: AskPoint?
    var steps: [AskStep] = []
    var text = ""
    var places: [AskCitation] = []
    /// Places a web lookup is still reading, by lookup id, in arrival order.
    var drafts: [(id: String, place: Place)] = []
    var reach: IsochroneGeometry?
    var browse: QueryIntent?
    var followUps: [String]?
    var sources: [AskSource]?
    var trip: AskTrip?
    /// Nil until the trip arrives.
    var plan: AskTripPlan?
    var route: AskSaved?
    var canvas: AskSaved?
    var startedAt: Date
    var finishedAt: Date?
    var status: Status = .running
    var error: String?

    static func == (a: AskExchange, b: AskExchange) -> Bool {
        a.id == b.id && a.question == b.question && a.steps == b.steps && a.text == b.text && a.places == b.places
            && a.drafts.map(\.id) == b.drafts.map(\.id) && a.drafts.map(\.place) == b.drafts.map(\.place) && a.reach == b.reach
            && a.browse == b.browse && a.followUps == b.followUps && a.sources == b.sources && a.status == b.status && a.error == b.error
            && a.finishedAt == b.finishedAt && a.trip == b.trip && a.plan == b.plan && a.route == b.route && a.canvas == b.canvas
    }

    /// Finished with nothing to show.
    var isEmpty: Bool { status == .done && text.isEmpty && places.isEmpty && trip == nil && route == nil && canvas == nil }
}

/// Where the user is, sent with each question (`AskWhere`).
nonisolated struct AskWhere: Encodable, Equatable, Sendable {
    var lat: Double?
    var lng: Double?
    var here: AskPoint?
    var places: [AskEndpoint]?
    var units: String?
}

nonisolated struct AskRequest: Encodable, Sendable {
    var question: String
    var history: [AskTurn]?
    var skill: String?
    var placeId: String?
    var point: AskPoint?
    var lat: Double?
    var lng: Double?
    var here: AskPoint?
    var places: [AskEndpoint]?
    var units: String?
}

/// A saved conversation (`AskThread`), kept as its JSON so fields the web adds survive a rewrite.
nonisolated struct AskThread: Equatable, Sendable, Identifiable {
    var row: [String: JSONValue]

    init?(json: JSONValue) {
        guard let row = json.objectValue, row["id"]?.stringValue != nil else { return nil }
        self.row = row
    }

    init(row: [String: JSONValue]) { self.row = row }

    var id: String { row["id"]?.stringValue ?? "" }
    var title: String { row["title"]?.stringValue ?? "" }
    /// Epoch milliseconds, last used.
    var at: Double { row["at"]?.numberValue ?? 0 }
    var createdAt: Double { row["createdAt"]?.numberValue ?? at }
    var exchanges: [AskExchange] { (row["exchanges"]?.arrayValue ?? []).compactMap(AskThreads.exchange) }
    /// The last answer, for the list's second line.
    var snippet: String { row["exchanges"]?.arrayValue?.last?["text"]?.stringValue ?? "" }
}

/// The account's `ask` preferences (`ask-preferences.types.ts`), each field falling back to its default.
nonisolated struct AskPreferences: Equatable, Sendable {
    var enabled = true
    var suggest = true
    var shareLocation = true
    var webSearch = true
    var saveHistory = true
    /// One of `AskThreads.keepDaysOptions`; 0 keeps conversations forever.
    var keepDays = 30

    init() {}

    init(json: JSONValue?) {
        let flag = { (key: String, fallback: Bool) in json?[key]?.boolValue ?? fallback }
        enabled = flag("enabled", true)
        suggest = flag("suggest", true)
        shareLocation = flag("shareLocation", true)
        webSearch = flag("webSearch", true)
        saveHistory = flag("saveHistory", true)
        let days = json?["keepDays"]?.numberValue.map(Int.init) ?? 30
        keepDays = AskThreads.keepDaysOptions.contains(days) ? days : 30
    }

    var json: JSONValue {
        .object(["enabled": .bool(enabled), "suggest": .bool(suggest), "shareLocation": .bool(shareLocation), "webSearch": .bool(webSearch),
                 "saveHistory": .bool(saveHistory), "keepDays": .number(Double(keepDays))])
    }

    @MainActor static var current: AskPreferences { AskPreferencesStore.shared.preferences }
}
