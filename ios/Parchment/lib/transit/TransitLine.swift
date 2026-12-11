import Foundation
import ParchmentKit

/// The pure half of `transit-route.store.ts` and `TransitRouteDetailPanel.vue`: a line's directions, which way a run
/// travels, when it calls at each stop, and the ids a board hands the line page.
nonisolated enum TransitLine {
    typealias Stop = TransitRouteDetail.Stop

    /// "To {last}" then "To {first}"; none for a line of fewer than two stops. The web has no departure context to label
    /// them otherwise (*Open questions* 1).
    static func directions(_ stops: [Stop]) -> [String] {
        guard stops.count >= 2, let first = stops.first, let last = stops.last else { return [] }
        return [t("place.transit.toStop", ["stop": last.stopName]), t("place.transit.toStop", ["stop": first.stopName])]
    }

    /// The chosen direction when it is one of the line's, else the first.
    static func activeDirection(_ selected: String?, directions: [String]) -> String? {
        selected.flatMap { directions.contains($0) ? $0 : nil } ?? directions.first
    }

    /// The second direction reverses the stop list.
    static func isReversed(_ direction: String?, directions: [String]) -> Bool {
        directions.count >= 2 && direction.map { directions.firstIndex(of: $0) == 1 } == true
    }

    private static func index(of call: TripStopTime, in stops: [Stop]) -> Int? {
        stops.firstIndex { stop in
            stop.stopId == call.stopId
                || call.parentStation.map { stop.stopId == $0 || stop.parentStation == $0 } == true
        }
    }

    /// `tripDirection`: read off where the run's first and last calls sit on the line; nil when it can't tell.
    static func tripDirection(_ calls: [TripStopTime], stops: [Stop], directions: [String]) -> String? {
        guard let first = calls.lazy.compactMap({ index(of: $0, in: stops) }).first,
              let last = calls.reversed().lazy.compactMap({ index(of: $0, in: stops) }).first,
              first != last
        else { return nil }
        let wanted = last < first ? 1 : 0
        return directions.indices.contains(wanted) ? directions[wanted] : nil
    }

    /// `stopTimeMap`: each call filed under its platform and its station, since a line's list may carry either.
    static func stopTimes(_ calls: [TripStopTime]) -> [String: Date] {
        var map: [String: Date] = [:]
        for call in calls {
            guard let date = (call.departureTime ?? call.arrivalTime).flatMap(ISODate.parse) else { continue }
            map[call.stopId] = date
            if let parent = call.parentStation { map[parent] = date }
        }
        return map
    }

    /// When the followed run calls at a stop, by its own id or its station's.
    static func time(at stop: Stop, in times: [String: Date]) -> Date? {
        times[stop.stopId] ?? stop.parentStation.flatMap { times[$0] }
    }

    /// The followed run's last call, which is what riders call it.
    static func destination(_ calls: [TripStopTime], stops: [Stop]) -> String? {
        guard let last = calls.last else { return nil }
        return stops.first { $0.stopId == last.stopId || (last.parentStation != nil && $0.parentStation == last.parentStation) }?.stopName
    }

    /// Whether a stop is behind the followed run: before its first timed call, or past its time.
    /// A selected vehicle at fractional stop index `selectedAt` decides instead of the timetable (`isStopPassedBySelected`).
    static func isPassed(_ index: Int, stops: [Stop], times: [String: Date], now: Date, selectedAt: Double? = nil) -> Bool {
        if let selectedAt { return Double(index) < selectedAt }
        guard !times.isEmpty else { return false }
        let firstTimed = stops.firstIndex { time(at: $0, in: times) != nil } ?? -1
        if index < firstTimed { return true }
        return time(at: stops[index], in: times).map { $0 < now } ?? false
    }

    /// `boardRunTripId`: a board's run id without its service-day prefix and the feed's own prefix.
    static func boardRunTripId(_ runId: String, feedId: String) -> String {
        let trip = runId.replacing(/^\d{8}_\d{1,2}:\d{2}_/, with: "")
        return trip.hasPrefix("\(feedId)_") ? String(trip.dropFirst(feedId.count + 1)) : trip
    }

    /// The run a board's departure is, as the line page follows it; nil without a feed or a run id.
    static func runTrip(_ departure: TransitDeparture, feedId: String?) -> String? {
        guard let feedId, let run = departure.trip?.id else { return nil }
        return boardRunTripId(run, feedId: feedId)
    }

    /// Is the other line running at this stop? Unknown until its board is read, and unknown isn't no.
    static func isRunning(_ routeId: String, at stop: Stop, known: Set<String>, runningAt: [String: Set<String>]) -> Bool {
        guard known.contains(stop.stopId) else { return true }
        return runningAt[stop.stopId]?.contains(routeId) ?? true
    }
}
