import Foundation

/// The web's lib/directions/saved-trip.ts, plus reading a saved trip's body leniently.
nonisolated enum SavedTrips {
    /// Query keys that address one stored copy of a trip rather than describe it.
    private static let copyKeys: Set<String> = ["pt", "st"]

    /// The planning inputs from a trip URL's query, without any stored copy's address. A list stays a list.
    static func requestQuery(_ query: [String: JSONValue]) -> [String: JSONValue] {
        query.filter { !copyKeys.contains($0.key) && $0.value != .null }.mapValues { value in
            if case .array(let items) = value { return .array(items.filter { $0 != .null }) }
            return value
        }
    }

    /// The same way to go, between the same places, leaving at the same time.
    static func key(request: [String: JSONValue], segments: [SignatureSegment]?, startTime: String) -> String {
        let waypoints = strings(request["wp"]).joined(separator: "|")
        let start = ISODate.parse(startTime).map { String(Int64(($0.timeIntervalSince1970 * 1000).rounded())) } ?? "NaN"
        return [waypoints, TripSignature.of(segments ?? []), start].joined(separator: "#")
    }

    /// First and last waypoint labels, for naming a trip.
    static func endpoints(_ request: [String: JSONValue]) -> (from: String?, to: String?) {
        let waypoints = DirectionsUrl.parse(directionsQuery(request))?.waypoints ?? []
        return (waypoints.first?.label, waypoints.last?.label)
    }

    /// The request as the router's directions query.
    static func directionsQuery(_ request: [String: JSONValue]) -> DirectionsUrlQuery {
        DirectionsUrlQuery(wp: strings(request["wp"]), wpid: strings(request["wpid"]), mode: strings(request["mode"]).first,
                           sort: strings(request["sort"]).first, depart: strings(request["depart"]).first)
    }

    /// `{ request, trip }`, needing only the trip's id and times; nil when those aren't there.
    static func parseBody(_ json: JSONValue) -> SavedTripBody? {
        guard let body = json.objectValue, let trip = body["trip"]?.objectValue,
              let id = trip["id"]?.stringValue, let start = trip["startTime"]?.stringValue, let end = trip["endTime"]?.stringValue
        else { return nil }
        return SavedTripBody(request: body["request"]?.objectValue ?? [:], trip: trip, tripId: id, startTime: start, endTime: end)
    }

    /// The body as it's sealed: `{ request, trip }`.
    static func bodyText(_ body: SavedTripBody) -> String {
        JSONText.object([("request", .object(body.request)), ("trip", .object(body.trip))])
    }

    /// "Tue, Mar 4 · 9:05 – 9:40 AM", from the body's times.
    static func when(_ body: SavedTripBody, locale: Locale = .current, timeZone: TimeZone = .current) -> String? {
        guard let start = ISODate.parse(body.startTime), let end = ISODate.parse(body.endTime) else { return nil }
        var style = Date.FormatStyle(locale: locale, timeZone: timeZone).weekday(.abbreviated).month(.abbreviated).day()
        style.calendar = Calendar(identifier: .gregorian)
        return "\(start.formatted(style)) · \(TripDisplay.timeRange(start, end, timeZone: timeZone, locale: locale))"
    }

    private static func strings(_ value: JSONValue?) -> [String] {
        switch value {
        case .array(let items)?: items.compactMap(\.stringValue)
        case .string(let text)?: [text]
        case .number(let n)?: [JSONText.number(n)]
        default: []
        }
    }
}
