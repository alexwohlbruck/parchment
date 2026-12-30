import Foundation

/// The web's `lib/transit/departure-board.ts`: a transit leg's runs from its boarding stop. Times are epoch
/// milliseconds. The phone's board adds its cards in an extension.
public nonisolated enum DepartureBoard {
    /// How far back runs are fetched and kept, so recent departures stay as context.
    public static let pastWindowMs = 30 * 60_000.0
    /// A ride's departures are asked for again this often while it is waited for or ridden.
    public static let refreshMs = 30_000.0

    /// One run a rider could board.
    public struct Option: Equatable, Sendable, Identifiable {
        public var ms: Double
        public var realTime: Bool
        public var delaySec: Double?
        public var scheduledMs: Double?
        public var cancelled: Bool
        public var route: Route?
        public var tripId: String?

        public var id: Double { ms }

        public init(ms: Double, realTime: Bool, delaySec: Double? = nil, scheduledMs: Double? = nil, cancelled: Bool = false,
                    route: Route? = nil, tripId: String? = nil) {
            self.ms = ms
            self.realTime = realTime
            self.delaySec = delaySec
            self.scheduledMs = scheduledMs
            self.cancelled = cancelled
            self.route = route
            self.tripId = tripId
        }
    }

    public struct Route: Equatable, Sendable {
        public var shortName: String
        public var color: String?
        public var textColor: String?
        public var shape: String?

        public init(shortName: String, color: String? = nil, textColor: String? = nil, shape: String? = nil) {
            self.shortName = shortName
            self.color = color
            self.textColor = textColor
            self.shape = shape
        }
    }

    /// What the board needs of a leg: its line names, direction and stop.
    public struct Leg: Equatable, Sendable {
        public var names: [String]
        public var directionId: String?
        public var headsign: String?
        public var stop: Coordinates?
        public var lineName: String?
        public var lineColor: String?
        public var lineTextColor: String?
        public var lineShape: String?
        public var options: [Route]

        public init(_ segment: TimelineSegment) {
            let td = segment.transitDetails
            options = (td?["routeOptions"]?.arrayValue ?? []).compactMap { option in
                option["shortName"]?.stringValue.map {
                    Route(shortName: $0, color: option["color"]?.stringValue, textColor: option["textColor"]?.stringValue,
                          shape: option["shape"]?.stringValue)
                }
            }
            names = options.isEmpty ? [segment.lineName].compactMap { $0 } : options.map(\.shortName)
            directionId = td?["directionId"]?.stringValue ?? td?["directionId"]?.numberValue.map { String(Int($0)) }
            headsign = segment.headsign
            stop = PortolanBullets.boardingPoint(segment)
            lineName = segment.lineName
            lineColor = segment.lineColor
            lineTextColor = segment.lineTextColor
            lineShape = segment.lineShape
        }

        /// A run's line in the leg's own colours, which carry the curation the feed's lack.
        public func route(_ shortName: String) -> Route {
            options.first { $0.shortName == shortName }
                ?? Route(shortName: shortName, color: lineColor, textColor: lineTextColor, shape: lineShape)
        }
    }

    /// The fetched runs that are this leg's line, heading the same way; cancelled runs stay, struck through.
    public static func pool(_ all: [NearbyDeparture], leg: Leg) -> [NearbyDeparture] {
        let sameLine = all.filter { leg.names.contains($0.route?.shortName ?? "") }
        if let direction = leg.directionId {
            let same = sameLine.filter { $0.directionId == direction }
            return same.isEmpty ? sameLine : same
        }
        let same = sameLine.filter { $0.headsign?.lowercased() == leg.headsign?.lowercased() }
        return same.count >= 2 ? same : sameLine
    }

    /// One run per departure minute, soonest first: live when any row predicts it, cancelled only when every row says so.
    public static func runs(_ pool: [NearbyDeparture], leg: Leg, from: Double) -> [Option] {
        var byMs: [Double: Option] = [:]
        for row in pool {
            guard let ms = row.ms, ms >= from else { continue }
            let scheduled = row.scheduledDepartureTime.flatMap(ISODate.parse).map { $0.timeIntervalSince1970 * 1000 }
            if var run = byMs[ms] {
                run.realTime = run.realTime || row.realTime
                run.delaySec = run.delaySec ?? row.delay
                run.scheduledMs = run.scheduledMs ?? scheduled
                run.cancelled = run.cancelled && row.cancelled
                run.route = run.route ?? row.route?.shortName.map(leg.route)
                run.tripId = run.tripId ?? row.tripId
                byMs[ms] = run
            } else {
                byMs[ms] = Option(ms: ms, realTime: row.realTime, delaySec: row.delay, scheduledMs: scheduled, cancelled: row.cancelled,
                                  route: row.route?.shortName.map(leg.route), tripId: row.tripId)
            }
        }
        return byMs.values.sorted { $0.ms < $1.ms }
    }

    /// The run the plan booked: its trip when the feed names it, else the one timetabled closest to `plannedMs`.
    public static func booked(_ runs: [Option], tripId: String?, plannedMs: Double) -> Option? {
        if let tripId, let run = runs.first(where: { $0.tripId == tripId }) { return run }
        let off = { (run: Option) in abs((run.scheduledMs ?? run.ms) - plannedMs) }
        return runs.filter { off($0) <= TransitRun.sameRunMs }.min { off($0) < off($1) }
    }
}
