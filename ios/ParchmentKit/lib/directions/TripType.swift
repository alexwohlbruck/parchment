import Foundation

// The web's lib/directions/trip-type.ts: a trip's type is the combination of modes, not the longest one.

public nonisolated struct TripTypeSegment: Equatable, Sendable {
    public var mode: String
    public var duration: Double
    public var waitSeconds: Double?
    public var routeType: String?
    /// The shared vehicle's type when the segment is a shared ride; `shared` marks one without a type.
    public var sharedVehicleType: String?
    public var shared: Bool

    public init(mode: String, duration: Double = 0, waitSeconds: Double? = nil, routeType: String? = nil,
         sharedVehicleType: String? = nil, shared: Bool? = nil) {
        self.mode = mode
        self.duration = duration
        self.waitSeconds = waitSeconds
        self.routeType = routeType
        self.sharedVehicleType = sharedVehicleType
        self.shared = shared ?? (sharedVehicleType != nil)
    }
}

/// `key` is under `directions.tripTypes`; the icon comes from `iconMode`.
public nonisolated struct TripType: Equatable, Sendable {
    public var key: String
    public var iconMode: String

    public var labelKey: String { "directions.tripTypes.\(key)" }

    /// Walking below this in motion is access or transfer, not a journey of its own.
    private static let significantWalkSeconds = 900.0

    public static func of(_ segments: [TripTypeSegment]) -> TripType {
        func has(_ mode: String) -> Bool { segments.contains { $0.mode == mode } }
        let sharedSegment = segments.first { $0.shared }
        let scooter = sharedSegment?.sharedVehicleType == "scooter"

        if !has("transit") {
            if sharedSegment != nil { return TripType(key: scooter ? "scootershare" : "bikeshare", iconMode: "cycling") }
            if has("rideshare") { return TripType(key: "rideshare", iconMode: "rideshare") }
            if has("driving") { return TripType(key: "driving", iconMode: "driving") }
            if has("cycling") { return TripType(key: "cycling", iconMode: "cycling") }
            return TripType(key: "walking", iconMode: "walking")
        }
        if has("driving") { return TripType(key: "parkAndRide", iconMode: "transit") }
        if has("rideshare") { return TripType(key: "transitRideshare", iconMode: "transit") }
        if sharedSegment != nil { return TripType(key: scooter ? "transitScooter" : "transitBikeShare", iconMode: "transit") }
        if has("cycling") { return TripType(key: "transitBike", iconMode: "transit") }
        let walkSeconds = segments.filter { $0.mode == "walking" }
            .reduce(0) { $0 + movingDuration(duration: $1.duration, waitSeconds: $1.waitSeconds) }
        return TripType(key: walkSeconds >= significantWalkSeconds ? "transitWalking" : "transit", iconMode: "transit")
    }

    /// The ride the trip's icon represents: its longest transit segment.
    public static func longestTransitSegment(_ segments: [TripTypeSegment]) -> TripTypeSegment? {
        segments.filter { $0.mode == "transit" }.max { $0.duration < $1.duration }
    }

    /// Most common ways of getting around first, combined trips after.
    public static let order = [
        "transit", "transitWalking", "driving", "walking", "cycling", "bikeshare", "scootershare", "rideshare",
        "transitBikeShare", "transitScooter", "parkAndRide", "transitBike", "transitRideshare",
    ]

    /// A segment's duration without the wait folded into it.
    public static func movingDuration(duration: Double?, waitSeconds: Double?) -> Double {
        max(0, (duration ?? 0) - (waitSeconds ?? 0))
    }
}

nonisolated extension TimelineSegment {
    public var typeSegment: TripTypeSegment {
        TripTypeSegment(mode: mode, duration: duration, waitSeconds: waitSeconds, routeType: routeType,
                        sharedVehicleType: sharedVehicleType, shared: isShared)
    }
}
