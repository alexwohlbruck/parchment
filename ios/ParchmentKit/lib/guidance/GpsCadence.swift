import Foundation

/// The web's `lib/guidance/gps-cadence.ts`: how often guidance asks for a fix. Between fixes the engine dead-reckons
/// along the route, so a cruise with nothing to do can afford a sparser feed.
public nonisolated struct GpsCadence: Sendable {
    public init() {}

    public static let preciseIntervalMs = 1000
    public static let cruiseIntervalMs = 3000
    /// Under the ride estimator's 10 s freshness, so its fixes stay trusted.
    public static let rideIntervalMs = 5000
    /// Driving at least this fast (m/s, about 65 km/h) counts as cruising.
    public static let cruiseMinSpeed = 18.0
    /// Cruising this long before the feed relaxes.
    public static let cruiseSettleSec = 20.0
    /// The feed tightens this far, or this many seconds, before the next maneuver.
    public static let tightenMeters = 1500.0
    public static let tightenSec = 45.0
    /// Extra distance needed to relax again, so the boundary can't flap.
    private static let relaxMarginMeters = 500.0
    /// A ride tightens this close to the alighting stop.
    public static let alightTightenMeters = 800.0

    public nonisolated struct Ride: Equatable, Sendable {
        public var stopsLeft: Int
        public var remaining: Double

        public init(stopsLeft: Int, remaining: Double) {
            self.stopsLeft = stopsLeft
            self.remaining = remaining
        }
    }

    public nonisolated struct Input: Equatable, Sendable {
        /// Seconds.
        public var t: Double
        /// On the route and following it; anything else needs every fix.
        public var tracking: Bool
        public var mode: String
        public var speed: Double
        /// Metres to the next maneuver; nil when none is left.
        public var distanceToManeuver: Double?
        /// Aboard a transit ride.
        public var ride: Ride?

        public init(t: Double, tracking: Bool, mode: String, speed: Double, distanceToManeuver: Double? = nil, ride: Ride? = nil) {
            self.t = t
            self.tracking = tracking
            self.mode = mode
            self.speed = speed
            self.distanceToManeuver = distanceToManeuver
            self.ride = ride
        }
    }

    private var cruisingSince: Double?
    public private(set) var intervalMs = preciseIntervalMs

    @discardableResult
    public mutating func update(_ input: Input) -> Int {
        intervalMs = next(input)
        return intervalMs
    }

    public mutating func reset() {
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
