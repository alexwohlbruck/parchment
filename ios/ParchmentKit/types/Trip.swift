import Foundation

// The client's trip shapes: web/src/types/directions.types.ts `TripsResponse` over server/src/types/unified-routing.types.ts
// `TripOption` and `TimelineSegment`. The planner's answer is read as `JSONValue` and mapped once (`TripResponse`); each
// segment keeps the server's own object in `raw`, so later phases read any field without changing the decoder.

/// The modes the planner takes (`SelectedMode`); `biking` is `cycling` everywhere client-side.
public nonisolated enum SelectedMode {
    public static let multi = "multi"
    public static let walking = "walking"
    public static let driving = "driving"
    public static let biking = "biking"
    public static let transit = "transit"

    /// Modes a user can select; anything else stored falls back to `multi`.
    public static let selectable = [multi, walking, driving, biking, transit]
}

public nonisolated struct CurrencyAmount: Codable, Sendable, Equatable {
    public var amount: Double
    public var currency: String

    public init(amount: Double, currency: String) {
        self.amount = amount
        self.currency = currency
    }
}

/// One leg part, flattened from the planner's segment with its transit details lifted to the top (`mapSegment`).
public nonisolated struct TimelineSegment: Codable, Sendable, Equatable, Identifiable {
    public var id: String
    public var legIndex: Int
    public var mode: String
    public var vehicleType: String
    public var startTime: Date
    public var endTime: Date
    /// Seconds.
    public var duration: Double
    /// Metres.
    public var distance: Double
    public var waitSeconds: Double?
    public var geometry: [Coordinates] = []
    public var ownership: String = "personal"
    public var sharedMobilityDetails: JSONValue?
    public var lineName: String?
    public var lineColor: String?
    public var lineTextColor: String?
    /// Portolan's curated outline, set with the curated colour.
    public var lineShape: String?
    public var lineLongName: String?
    public var headsign: String?
    public var directionLabel: String?
    public var routeType: String?
    public var transitDetails: JSONValue?
    /// The waypoint the segment ends at, with the stop's place on a leg's last segment.
    public var end: JSONValue?
    public var raw: [String: JSONValue] = [:]

    public init(id: String, legIndex: Int, mode: String, vehicleType: String, startTime: Date, endTime: Date, duration: Double, distance: Double, waitSeconds: Double? = nil, geometry: [Coordinates] = [], ownership: String = "personal", sharedMobilityDetails: JSONValue? = nil, lineName: String? = nil, lineColor: String? = nil, lineTextColor: String? = nil, lineShape: String? = nil, lineLongName: String? = nil, headsign: String? = nil, directionLabel: String? = nil, routeType: String? = nil, transitDetails: JSONValue? = nil, end: JSONValue? = nil, raw: [String: JSONValue] = [:]) {
        self.id = id
        self.legIndex = legIndex
        self.mode = mode
        self.vehicleType = vehicleType
        self.startTime = startTime
        self.endTime = endTime
        self.duration = duration
        self.distance = distance
        self.waitSeconds = waitSeconds
        self.geometry = geometry
        self.ownership = ownership
        self.sharedMobilityDetails = sharedMobilityDetails
        self.lineName = lineName
        self.lineColor = lineColor
        self.lineTextColor = lineTextColor
        self.lineShape = lineShape
        self.lineLongName = lineLongName
        self.headsign = headsign
        self.directionLabel = directionLabel
        self.routeType = routeType
        self.transitDetails = transitDetails
        self.end = end
        self.raw = raw
    }

    public var sharedVehicleType: String? { sharedMobilityDetails?["vehicleType"]?.stringValue }

    public var isShared: Bool { sharedMobilityDetails != nil }
}

public nonisolated struct TripOption: Codable, Sendable, Equatable, Identifiable {
    public var id: String
    public var mode: String
    public var vehicleType: String
    public var totalDuration: Double
    public var totalDistance: Double
    public var segments: [TimelineSegment]
    public var startTime: Date
    public var endTime: Date
    public var isRecommended: Bool
    public var rank: Int
    public var cost: CurrencyAmount?
    public var co2Emissions: Double?
    public var departureProfile: JSONValue?
    public var vehicleInHand: JSONValue?

    public init(id: String, mode: String, vehicleType: String, totalDuration: Double, totalDistance: Double, segments: [TimelineSegment], startTime: Date, endTime: Date, isRecommended: Bool, rank: Int, cost: CurrencyAmount? = nil, co2Emissions: Double? = nil, departureProfile: JSONValue? = nil, vehicleInHand: JSONValue? = nil) {
        self.id = id
        self.mode = mode
        self.vehicleType = vehicleType
        self.totalDuration = totalDuration
        self.totalDistance = totalDistance
        self.segments = segments
        self.startTime = startTime
        self.endTime = endTime
        self.isRecommended = isRecommended
        self.rank = rank
        self.cost = cost
        self.co2Emissions = co2Emissions
        self.departureProfile = departureProfile
        self.vehicleInHand = vehicleInHand
    }
}
