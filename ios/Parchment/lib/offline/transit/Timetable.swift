import Foundation

/// Port of `web/src/lib/offline/transit/timetable.ts`: a saved area's scheduled transit, decoded for lookups.
nonisolated final class Timetable: @unchecked Sendable {
    static let day = 86_400
    static let stationTransferSeconds = 120
    static let nearbyTransferMetres = 250.0
    static let walkMetresPerSecond = 1.2

    struct Run: Equatable, Sendable {
        var trip: Int
        /// Epoch seconds the trip's GTFS times count from.
        var base: Int
    }

    struct Departure: Sendable {
        var stop: Int
        var pattern: Int
        var run: Run
        var position: Int
        var departure: Int
    }

    let pkg: TimetablePackage
    var stops: [TimetablePackage.Stop] { pkg.stops }
    var routes: [TimetablePackage.Route] { pkg.routes }
    let patternStops: [[Int]]
    /// Per trip, arrival and departure at each pattern stop, in GTFS seconds.
    let tripTimes: [[Int]]
    let tripsByPattern: [[Int]]
    /// Per stop, `(pattern, position)` pairs.
    let stopPatterns: [[(pattern: Int, position: Int)]]
    /// Per stop, walking transfers both ways.
    let transfers: [[(stop: Int, seconds: Int)]]
    let children: [[Int]]
    /// Epoch seconds of each feed's service-day midnight on day 0.
    let dayZero: [Int]

    init(_ pkg: TimetablePackage) {
        self.pkg = pkg
        patternStops = pkg.patterns.map(\.stops)
        var tripsByPattern = [[Int]](repeating: [], count: pkg.patterns.count)
        tripTimes = pkg.trips.enumerated().map { i, trip in
            var t = 0
            tripsByPattern[trip.pattern].append(i)
            return trip.times.map { t += $0; return t }
        }
        self.tripsByPattern = tripsByPattern
        var stopPatterns = [[(pattern: Int, position: Int)]](repeating: [], count: pkg.stops.count)
        for (p, stops) in pkg.patterns.map(\.stops).enumerated() {
            for (i, s) in stops.enumerated() { stopPatterns[s].append((p, i)) }
        }
        self.stopPatterns = stopPatterns

        var transfers = [[(stop: Int, seconds: Int)]](repeating: [], count: pkg.stops.count)
        var seen = Set<Int64>()
        func add(_ a: Int, _ b: Int, _ seconds: Int) {
            let key = Int64(a) << 32 | Int64(b)
            guard a != b, !seen.contains(key) else { return }
            seen.insert(key)
            transfers[a].append((b, seconds))
        }
        for t in pkg.transfers where t.count >= 3 {
            add(t[0], t[1], t[2])
            add(t[1], t[0], t[2])
        }
        var children = [[Int]](repeating: [], count: pkg.stops.count)
        for (i, s) in pkg.stops.enumerated() { if let parent = s.parent { children[parent].append(i) } }
        for platforms in children { for a in platforms { for b in platforms { add(a, b, Self.stationTransferSeconds) } } }
        Self.addNearbyTransfers(pkg.stops, add)
        self.transfers = transfers
        self.children = children
        dayZero = pkg.feeds.map { Self.localMidnight(pkg.startDate, timeZone: $0.timezone) }
    }

    /// Feeds only list transfers among their own stops, so a bus to a subway needs one by distance.
    private static func addNearbyTransfers(_ stops: [TimetablePackage.Stop], _ add: (Int, Int, Int) -> Void) {
        let cell = nearbyTransferMetres / 111_195
        let key = { (x: Int, y: Int) in Int64(x) << 32 | Int64(UInt32(bitPattern: Int32(truncatingIfNeeded: y))) }
        let floor = { (v: Double) in Int((v / cell).rounded(.down)) }
        var grid: [Int64: [Int]] = [:]
        for (i, s) in stops.enumerated() { grid[key(floor(s.lng), floor(s.lat)), default: []].append(i) }
        for (a, s) in stops.enumerated() {
            let x = floor(s.lng), y = floor(s.lat)
            for dx in -2...2 {
                for dy in -1...1 {
                    for b in grid[key(x + dx, y + dy)] ?? [] where stops[b].feed != s.feed {
                        let metres = PlaceIndex.approxMeters(s.lng, s.lat, stops[b].lng, stops[b].lat)
                        if metres <= nearbyTransferMetres { add(a, b, Int((metres * 1.3 / walkMetresPerSecond).rounded(.toNearestOrAwayFromZero)) + 60) }
                    }
                }
            }
        }
    }

    /// Epoch seconds of local midnight on `yyyymmdd` in `timeZone`.
    static func localMidnight(_ yyyymmdd: String, timeZone: String) -> Int {
        let digits = Array(yyyymmdd)
        guard digits.count == 8, let y = Int(String(digits[0..<4])), let m = Int(String(digits[4..<6])), let d = Int(String(digits[6..<8])) else { return 0 }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: timeZone) ?? .gmt
        let date = calendar.date(from: DateComponents(year: y, month: m, day: d)) ?? .distantPast
        return Int(date.timeIntervalSince1970)
    }

    /// Epoch seconds when the package's last service day ends.
    var end: Int { (dayZero.min() ?? 0) + pkg.days * Self.day }

    /// Every run of a pattern that may be under way around `epoch`, by departure from its first stop.
    func runsAround(_ pattern: Int, epoch: Int) -> [Run] {
        let feed = routes[pkg.patterns[pattern].route].feed
        let today = Int((Double(epoch - dayZero[feed]) / Double(Self.day)).rounded(.down))
        var runs: [Run] = []
        for day in [today - 1, today, today + 1] where day >= 0 && day < pkg.days {
            let base = dayZero[feed] + day * Self.day
            for trip in tripsByPattern[pattern] where pkg.trips[trip].days & (1 << day) != 0 { runs.append(Run(trip: trip, base: base)) }
        }
        return runs.enumerated().sorted { a, b in
            let x = a.element.base + tripTimes[a.element.trip][1], y = b.element.base + tripTimes[b.element.trip][1]
            return x != y ? x < y : a.offset < b.offset
        }.map(\.element)
    }

    func arrival(_ run: Run, _ position: Int) -> Int { run.base + tripTimes[run.trip][position * 2] }
    func departure(_ run: Run, _ position: Int) -> Int { run.base + tripTimes[run.trip][position * 2 + 1] }

    /// The next departures from a stop or any of its platforms, soonest first.
    func departures(from stop: Int, after: Int, limit: Int) -> [Departure] {
        var out: [Departure] = []
        for s in [stop] + children[stop] {
            for (pattern, position) in stopPatterns[s] where position != patternStops[pattern].count - 1 {
                for run in runsAround(pattern, epoch: after) {
                    let at = departure(run, position)
                    if at >= after { out.append(Departure(stop: s, pattern: pattern, run: run, position: position, departure: at)) }
                }
            }
        }
        return Array(out.enumerated().sorted { a, b in
            a.element.departure != b.element.departure ? a.element.departure < b.element.departure : a.offset < b.offset
        }.prefix(limit).map(\.element))
    }
}
