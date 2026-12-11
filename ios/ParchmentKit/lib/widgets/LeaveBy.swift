import Foundation

/// Somewhere the user may be heading: a frequent, a saved place they keep going to, or a saved trip that leaves soon.
public nonisolated struct LeaveByDestination: Codable, Hashable, Sendable, Identifiable {
    public enum Kind: String, Codable, Sendable { case home, work, school, custom, place, trip }

    public var id: String
    public var kind: Kind
    public var name: String
    public var coordinates: Coordinates
    public var path: String
    /// A saved trip's own departure.
    public var departAt: Date?
    /// When a saved trip has to arrive by.
    public var arriveBy: Date?

    public init(id: String, kind: Kind, name: String, coordinates: Coordinates, path: String, departAt: Date? = nil, arriveBy: Date? = nil) {
        self.id = id
        self.kind = kind
        self.name = name
        self.coordinates = coordinates
        self.path = path
        self.departAt = departAt
        self.arriveBy = arriveBy
    }
}

/// Where the user most likely heads next, without a calendar: a saved trip leaving soon, then the places they arrive at
/// around this hour on this weekday, then the frequents by time of day.
public nonisolated enum LeaveByPrediction {
    /// One count per weekday and hour.
    public static let slots = 7 * 24
    /// Within this of a destination, the user is already there.
    public static let hereRadius: Double = 300
    /// An arrival this close to a place is a visit to it.
    public static let visitRadius: Double = 150
    /// A saved trip leaving within this is the next trip.
    public static let tripHorizon: TimeInterval = 4 * 3600
    /// Arrivals in the next hours that make a habit: seen at least twice.
    public static let habitThreshold = 2
    private static let habitHours = 3

    public static func slot(_ date: Date, calendar: Calendar = .current) -> Int {
        (calendar.component(.weekday, from: date) - 1) * 24 + calendar.component(.hour, from: date)
    }

    /// Arrivals at each place, by the weekday and hour they happened.
    public static func patterns(arrivals: [(coordinates: Coordinates, at: Date)], places: [(id: String, coordinates: Coordinates)],
                                calendar: Calendar = .current) -> [String: [Int]] {
        var counts: [String: [Int]] = [:]
        for arrival in arrivals {
            let nearest = places
                .map { ($0.id, $0.coordinates.meters(to: arrival.coordinates)) }
                .filter { $0.1 <= visitRadius }
                .min { $0.1 < $1.1 }
            guard let id = nearest?.0 else { continue }
            counts[id, default: Array(repeating: 0, count: slots)][slot(arrival.at, calendar: calendar)] += 1
        }
        return counts
    }

    /// Destinations in the order a widget offers them; the first is shown, the rest are a tap away.
    public static func rank(now: Date, here: Coordinates?, frequents: [LeaveByDestination], places: [LeaveByDestination] = [],
                            patterns: [String: [Int]] = [:], trips: [LeaveByDestination] = [], calendar: Calendar = .current) -> [LeaveByDestination] {
        let away = { (d: LeaveByDestination) in here.map { d.coordinates.meters(to: $0) > hereRadius } ?? true }
        let soon = trips
            .filter { trip in trip.departAt.map { $0 > now.addingTimeInterval(-120) && $0 < now.addingTimeInterval(tripHorizon) } ?? false }
            .sorted { $0.departAt! < $1.departAt! }
        let start = slot(now, calendar: calendar)
        let habit = { (d: LeaveByDestination) -> Int in
            guard let counts = patterns[d.id] else { return 0 }
            return (0..<habitHours).reduce(0) { $0 + counts[(start + $1) % slots] }
        }
        let habits = (frequents + places)
            .map { ($0, habit($0)) }
            .filter { $0.1 >= habitThreshold }
            .sorted { $0.1 > $1.1 }
            .map(\.0)
        let order: [LeaveByDestination.Kind] = calendar.component(.hour, from: now) < 12
            ? [.work, .school, .home, .custom]
            : [.home, .work, .school, .custom]
        let byTime = frequents.enumerated()
            .sorted { (order.firstIndex(of: $0.element.kind) ?? order.count, $0.offset) < (order.firstIndex(of: $1.element.kind) ?? order.count, $1.offset) }
            .map(\.element)
        var seen = Set<String>()
        return (soon + habits + byTime).filter { away($0) && seen.insert($0.id).inserted }
    }
}

/// What the widget says about a plan at a moment.
public nonisolated enum LeaveByStatus: Equatable, Sendable {
    /// Counting down to leaving.
    case leaveIn(Date)
    case leaveNow
    case late(minutes: Int)

    /// Inside this, the countdown takes the accent.
    public static let soon: TimeInterval = 5 * 60
    /// "Leave now" holds this long past the departure before the plan is gone.
    public static let grace: TimeInterval = 2 * 60

    /// Nil once the plan has left without the user, unless a trip has to arrive by a time, when it says how late.
    public static func of(leave: Date, arrive: Date, arriveBy: Date? = nil, now: Date) -> LeaveByStatus? {
        if let arriveBy, now.addingTimeInterval(arrive.timeIntervalSince(leave)) > arriveBy, now >= leave {
            return .late(minutes: max(1, Int((now.addingTimeInterval(arrive.timeIntervalSince(leave)).timeIntervalSince(arriveBy) / 60).rounded(.up))))
        }
        if leave.timeIntervalSince(now) >= 60 { return .leaveIn(leave) }
        if now.timeIntervalSince(leave) <= grace { return .leaveNow }
        return nil
    }

    /// The moments the status changes: the accent turning on, leave now, and the plan going.
    public static func changes(leave: Date, now: Date) -> [Date] {
        [leave.addingTimeInterval(-soon), leave.addingTimeInterval(-60), leave.addingTimeInterval(grace)].filter { $0 > now }
    }
}

public nonisolated extension LeaveByDestination {
    init(_ frequent: PlatformSnapshot.Frequent) {
        self.init(id: frequent.id, kind: Kind(rawValue: frequent.type) ?? .custom, name: frequent.name, coordinates: frequent.coordinates,
                  path: frequent.path)
    }

    init(_ place: PlatformSnapshot.Place) {
        self.init(id: place.id, kind: .place, name: place.name, coordinates: place.coordinates, path: place.path)
    }

    /// The SF Symbol it wears in a widget.
    var symbol: String {
        switch kind {
        case .home: "house.fill"
        case .work: "briefcase.fill"
        case .school: "graduationcap.fill"
        case .trip: "point.bottomleft.forward.to.point.topright.scurvepath.fill"
        case .custom, .place: "star.fill"
        }
    }
}

/// When Leave by asks the planner again: once the plan shown has gone, else every 15 minutes, every 2 hours overnight.
public nonisolated enum LeaveByReload {
    public static func next(after now: Date, leave: Date?, calendar: Calendar = .current) -> Date {
        if calendar.component(.hour, from: now) < 5 { return now.addingTimeInterval(2 * 3600) }
        let regular = now.addingTimeInterval(15 * 60)
        guard let gone = leave?.addingTimeInterval(LeaveByStatus.grace), gone > now else { return regular }
        return min(regular, gone)
    }
}
