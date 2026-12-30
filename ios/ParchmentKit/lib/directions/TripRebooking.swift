import Foundation

/// The web's `lib/directions/trip-rebooking.ts`: a trip moved onto another run by schedule arithmetic, no re-plan. Unlike
/// the web it works on a copy (*Open questions* 2). Times are epoch milliseconds.
public nonisolated enum TripRebooking {
    /// The next run of segment `index`'s line at or after `min`.
    public typealias NextDeparture = (_ index: Int, _ min: Double) async -> Double?

    /// The trip with segment `index` on the run leaving at `departure`; nil when nothing changes or it can't be boarded.
    public static func change(_ trip: TripOption, segment index: Int, to departure: Double, next: NextDeparture) async -> TripOption? {
        var segments = trip.segments
        let delta = departure - ms(segments[index].startTime)
        guard abs(delta) >= 1000 else { return nil }
        if !segments[..<index].contains(where: { $0.mode == "transit" }) {
            for i in 0..<index { segments[i].shift(by: delta) }
        } else if index > 0, segments[index - 1].mode == "walking" {
            let wait = (segments[index - 1].waitSeconds ?? 0) + delta / 1000
            guard wait >= 0 else { return nil }
            segments[index - 1].retime(start: segments[index - 1].startTime, end: date(ms(segments[index - 1].endTime) + delta),
                                       duration: segments[index - 1].duration + delta / 1000, wait: wait)
        } else if delta < 0 {
            return nil
        }
        segments[index].shift(by: delta)
        segments = await cascade(segments, after: index, next: next)
        return rolledUp(trip, segments)
    }

    /// Re-times every segment after `index` from where it ends: walks restart, rides take their line's earliest catchable run.
    public static func cascade(_ input: [TimelineSegment], after index: Int, next: NextDeparture) async -> [TimelineSegment] {
        var segments = input
        var cursor = ms(segments[index].endTime)
        for i in segments.indices where i > index {
            let segment = segments[i]
            if segment.mode != "transit" {
                let moving = max(0, (segment.duration - (segment.waitSeconds ?? 0)) * 1000)
                segments[i].retime(start: date(cursor), end: date(cursor + moving), duration: moving / 1000, wait: nil)
                cursor += moving
            } else {
                let planned = ms(segment.startTime)
                let departure = await next(i, cursor) ?? (cursor > planned ? cursor : planned)
                let prev = segments[i - 1]
                if prev.mode != "transit", departure > ms(prev.endTime) {
                    let wait = departure - ms(prev.endTime)
                    segments[i - 1].retime(start: prev.startTime, end: date(departure), duration: prev.duration + wait / 1000, wait: wait / 1000)
                }
                segments[i].shift(by: departure - planned)
                cursor = ms(segments[i].endTime)
            }
        }
        return segments
    }

    private static func rolledUp(_ trip: TripOption, _ segments: [TimelineSegment]) -> TripOption {
        var trip = trip
        trip.segments = segments
        if let first = segments.first, let last = segments.last {
            trip.startTime = first.startTime
            trip.endTime = last.endTime
            trip.totalDuration = last.endTime.timeIntervalSince(first.startTime)
        }
        return trip
    }

    private static func ms(_ date: Date) -> Double { date.timeIntervalSince1970 * 1000 }
    private static func date(_ ms: Double) -> Date { Date(timeIntervalSince1970: ms / 1000) }
}

extension TimelineSegment {
    /// Moves the segment and every call it lists by `ms`.
    public nonisolated mutating func shift(by ms: Double) {
        let seconds = ms / 1000
        startTime += seconds
        endTime += seconds
        transitDetails = transitDetails.map { Self.shiftingCalls($0, by: seconds) }
        syncRaw()
    }

    /// Sets the segment's times; `wait` is the platform wait folded into its end.
    public nonisolated mutating func retime(start: Date, end: Date, duration: Double, wait: Double?) {
        startTime = start
        endTime = end
        self.duration = duration
        waitSeconds = wait
        syncRaw()
    }

    /// Puts the segment on the run `ride` describes (`VehicleSwitch.retargetedRide`): its line, trip, times, and only the
    /// stops it calls at.
    public nonisolated mutating func ride(_ ride: TransitSegmentInput) {
        let date = { (ms: Double?) in ms.map { Date(timeIntervalSince1970: $0 / 1000) } }
        startTime = date(ride.startMs) ?? startTime
        endTime = date(ride.endMs) ?? endTime
        duration = ride.duration ?? duration
        lineName = ride.lineName
        lineColor = ride.lineColor
        lineTextColor = ride.lineTextColor
        routeType = ride.routeType
        headsign = ride.headsign
        if case .object(var fields)? = transitDetails {
            let time = { (ms: Double?) in ms.map { JSONValue.string(ISODate.format(Date(timeIntervalSince1970: $0 / 1000))) } ?? .null }
            let retimed = { (stop: JSONValue?, input: TransitStopInput?) -> JSONValue? in
                guard case .object(var s)? = stop, let input else { return stop }
                s["arrivalTime"] = time(input.arrivalMs)
                s["departureTime"] = time(input.departureMs)
                return .object(s)
            }
            fields["trip"] = ride.tripId.map { .object(["id": .string($0)]) } ?? .null
            fields["shortName"] = ride.lineName.map(JSONValue.string) ?? .null
            fields["color"] = ride.lineColor.map(JSONValue.string) ?? .null
            fields["textColor"] = ride.lineTextColor.map(JSONValue.string) ?? .null
            fields["headsign"] = ride.headsign.map(JSONValue.string) ?? .null
            if let realTime = ride.realTimeData { fields["realTimeData"] = .bool(realTime) }
            if let delay = ride.delay { fields["delay"] = .number(Double(delay)) }
            fields["departureStop"] = retimed(fields["departureStop"], ride.departureStop)
            fields["arrivalStop"] = retimed(fields["arrivalStop"], ride.arrivalStop)
            if case .array(let stops)? = fields["stops"], stops.count >= 2 {
                let kept = ride.intermediateStops.reduce(into: [String: TransitStopInput]()) { $0[$1.key] = $1 }
                let middle = stops.dropFirst().dropLast().compactMap { stop -> JSONValue? in
                    let key = stop["id"]?.stringValue?.nilIfEmpty ?? stop["name"]?.stringValue ?? ""
                    return kept[key].flatMap { retimed(stop, $0) }
                }
                fields["stops"] = .array([retimed(stops.first, ride.departureStop) ?? stops[0]] + middle
                                         + [retimed(stops.last, ride.arrivalStop) ?? stops[stops.count - 1]])
            }
            transitDetails = .object(fields)
        }
        syncRaw()
    }

    /// Ends the ride at intermediate stop `exit`, from `stops` as planned, along the shape cut to it. Follows `ride(_:)`,
    /// which drops the stops after it.
    public nonisolated mutating func endRide(at exit: TransitStopInput, plannedStops stops: JSONValue?, geometry: [Coordinates], distance: Double) {
        self.geometry = geometry
        self.distance = distance
        raw["geometry"] = .array(geometry.map { .object(["lat": .number($0.lat), "lng": .number($0.lng)]) })
        raw["distance"] = .number(distance)
        guard case .object(var fields)? = transitDetails else { return syncRaw() }
        let time = { (ms: Double?) in ms.map { JSONValue.string(ISODate.format(Date(timeIntervalSince1970: $0 / 1000))) } ?? .null }
        var stop = stops?.arrayValue?.first { ($0["id"]?.stringValue?.nilIfEmpty ?? $0["name"]?.stringValue) == exit.key }?.objectValue
            ?? ["name": .string(exit.name)]
        stop["arrivalTime"] = time(exit.arrivalMs)
        stop["departureTime"] = time(exit.departureMs)
        fields["arrivalStop"] = .object(stop)
        if case .array(var kept)? = fields["stops"], !kept.isEmpty {
            kept[kept.count - 1] = .object(stop)
            fields["stops"] = .array(kept)
        }
        transitDetails = .object(fields)
        syncRaw()
    }

    /// Keeps the planner object the snapshot stores in step with the fields.
    private nonisolated mutating func syncRaw() {
        raw["startTime"] = .string(ISODate.format(startTime))
        raw["endTime"] = .string(ISODate.format(endTime))
        raw["duration"] = .number(duration)
        raw["waitSeconds"] = waitSeconds.map(JSONValue.number) ?? .null
        if let transitDetails, case .object(var details)? = raw["details"] {
            details["transitDetails"] = transitDetails
            raw["details"] = .object(details)
        }
    }

    private nonisolated static func shiftingCalls(_ details: JSONValue, by seconds: Double) -> JSONValue {
        guard case .object(var fields) = details else { return details }
        let shiftStop = { (stop: JSONValue) -> JSONValue in
            guard case .object(var s) = stop else { return stop }
            for key in ["arrivalTime", "departureTime"] {
                if let at = s[key]?.stringValue.flatMap(ISODate.parse) { s[key] = .string(ISODate.format(at + seconds)) }
            }
            return .object(s)
        }
        for key in ["departureStop", "arrivalStop"] { if let stop = fields[key] { fields[key] = shiftStop(stop) } }
        if case .array(let stops)? = fields["stops"] { fields["stops"] = .array(stops.map(shiftStop)) }
        return .object(fields)
    }
}
