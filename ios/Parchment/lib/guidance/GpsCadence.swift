import Foundation

/// The web's `lib/guidance/gps-cadence.ts`: how often guidance asks for a fix. Between fixes the engine dead-reckons
/// along the route, so a cruise with nothing to do can afford a sparser feed.
nonisolated struct GpsCadence: Sendable {
    static let preciseIntervalMs = 1000
    static let cruiseIntervalMs = 3000
    /// Under the ride estimator's 10 s freshness, so its fixes stay trusted.
    static let rideIntervalMs = 5000
    /// Driving at least this fast (m/s, about 65 km/h) counts as cruising.
    static let cruiseMinSpeed = 18.0
    /// Cruising this long before the feed relaxes.
    static let cruiseSettleSec = 20.0
    /// The feed tightens this far, or this many seconds, before the next maneuver.
    static let tightenMeters = 1500.0
    static let tightenSec = 45.0
    /// Extra distance needed to relax again, so the boundary can't flap.
    private static let relaxMarginMeters = 500.0
    /// A ride tightens this close to the alighting stop.
    static let alightTightenMeters = 800.0

    nonisolated struct Ride: Equatable, Sendable {
        var stopsLeft: Int
        var remaining: Double
    }

    nonisolated struct Input: Equatable, Sendable {
        /// Seconds.
        var t: Double
        /// On the route and following it; anything else needs every fix.
        var tracking: Bool
        var mode: String
        var speed: Double
        /// Metres to the next maneuver; nil when none is left.
        var distanceToManeuver: Double?
        /// Aboard a transit ride.
        var ride: Ride?
    }

    private var cruisingSince: Double?
    private(set) var intervalMs = preciseIntervalMs

    @discardableResult
    mutating func update(_ input: Input) -> Int {
        intervalMs = next(input)
        return intervalMs
    }

    mutating func reset() {
        cruisingSince = nil
        intervalMs = Self.preciseIntervalMs
    }

    private mutating func next(_ input: Input) -> Int {
        guard input.tracking else {
            cruisingSince = nil
            return Self.preciseIntervalMs
        }
        if let ride = input.ride {
            cruisingSince = nil
            return ride.stopsLeft > 1 && ride.remaining > Self.alightTightenMeters ? Self.rideIntervalMs : Self.preciseIntervalMs
        }
        guard input.mode == "driving", input.speed >= Self.cruiseMinSpeed else {
            cruisingSince = nil
            return Self.preciseIntervalMs
        }
        let since = cruisingSince ?? input.t
        cruisingSince = since
        let relaxed = intervalMs == Self.cruiseIntervalMs
        let clearance = max(Self.tightenMeters, input.speed * Self.tightenSec) + (relaxed ? 0 : Self.relaxMarginMeters)
        let clear = input.distanceToManeuver.map { $0 > clearance } ?? true
        let settled = input.t - since >= Self.cruiseSettleSec
        return clear && settled ? Self.cruiseIntervalMs : Self.preciseIntervalMs
    }
}
