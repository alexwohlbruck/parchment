import Foundation

// The web's lib/directions/trip-type.ts and trip-groups.ts: a trip's type is the combination of modes, not the longest one.

nonisolated struct TripTypeSegment: Equatable, Sendable {
    var mode: String
    var duration: Double
    var waitSeconds: Double?
    var routeType: String?
    /// The shared vehicle's type when the segment is a shared ride; `shared` marks one without a type.
    var sharedVehicleType: String?
    var shared: Bool

    init(mode: String, duration: Double = 0, waitSeconds: Double? = nil, routeType: String? = nil,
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
nonisolated struct TripType: Equatable, Sendable {
    var key: String
    var iconMode: String

    var labelKey: String { "directions.tripTypes.\(key)" }

    /// Walking below this in motion is access or transfer, not a journey of its own.
    private static let significantWalkSeconds = 900.0

    static func of(_ segments: [TripTypeSegment]) -> TripType {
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
            .reduce(0) { $0 + TripDisplay.movingDuration(duration: $1.duration, waitSeconds: $1.waitSeconds) }
        return TripType(key: walkSeconds >= significantWalkSeconds ? "transitWalking" : "transit", iconMode: "transit")
    }

    /// The ride the trip's icon represents: its longest transit segment.
    static func longestTransitSegment(_ segments: [TripTypeSegment]) -> TripTypeSegment? {
        segments.filter { $0.mode == "transit" }.max { $0.duration < $1.duration }
    }

    /// Most common ways of getting around first, combined trips after.
    static let order = [
        "transit", "transitWalking", "driving", "walking", "cycling", "bikeshare", "scootershare", "rideshare",
        "transitBikeShare", "transitScooter", "parkAndRide", "transitBike", "transitRideshare",
    ]

    /// Trips by type, common types first, each group in rank order.
    static func groups<T>(_ trips: [T], rank: (T) -> Int, segments: (T) -> [TripTypeSegment]) -> [TripGroup<T>] {
        var keys: [String] = []
        var members: [String: [T]] = [:]
        for trip in TripDisplay.byRank(trips, rank: rank) {
            let key = of(segments(trip)).key
            if members[key] == nil { keys.append(key) }
            members[key, default: []].append(trip)
        }
        func position(_ key: String) -> Int { order.firstIndex(of: key) ?? order.count }
        let ordered = keys.enumerated().sorted { a, b in
            let (pa, pb) = (position(a.element), position(b.element))
            return pa != pb ? pa < pb : a.offset < b.offset
        }
        return ordered.map { TripGroup(key: $0.element, trips: members[$0.element] ?? []) }
    }
}

nonisolated struct TripGroup<T> {
    var key: String
    var trips: [T]
}
