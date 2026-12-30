import Foundation
import ParchmentKit

/// Port of `web/src/lib/offline/offline-trips.ts`: trips planned on the device from saved areas, in the server
/// planner's JSON shape so Directions maps them unchanged.
nonisolated enum OfflineTrips {
    struct Region: Sendable {
        var id: String
        var graph: StreetGraph?
        var timetable: Timetable?
        /// Per timetable stop, its nearest walkable node, or -1.
        var stopNodes: [Int]?
    }

    struct Request: Sendable {
        var origin: Coordinates
        var destination: Coordinates
        /// `walking`, `biking`, `transit` or `multi`.
        var selectedMode: String
        var departAfter: Date
        var requestId: String?
    }

    static let maxAccessSeconds = 15.0 * 60
    static let detour = 1.25
    static let transitOptions = 3
    static let walkLimitMetres = 8000.0
    static let dataSource: JSONValue = .object(["id": .string(PackagePlaceMapping.sourceId), "name": .string("Saved area"),
                                                "url": .string(""), "type": .string("gtfs_static")])

    private static func iso(_ epoch: Double) -> String { ISODate.format(Date(timeIntervalSince1970: epoch)) }
    private static func epoch(_ text: String) -> Double { ISODate.parse(text)?.timeIntervalSince1970 ?? 0 }
    private static func meters(_ a: Coordinates, _ b: Coordinates) -> Double { PlaceIndex.approxMeters(a.lng, a.lat, b.lng, b.lat) }
    private static func coordinate(_ c: Coordinates) -> JSONValue { .object(["lat": .number(c.lat), "lng": .number(c.lng)]) }

    static func stopNodes(_ graph: StreetGraph, _ timetable: Timetable) -> [Int] {
        timetable.stops.map { graph.nearestNode(lng: $0.lng, lat: $0.lat, profile: .walking, maxMeters: 250) ?? -1 }
    }

    /// The saved area covering both ends, preferring one with the data the mode needs.
    private static func region(_ regions: [Region], _ a: Coordinates, _ b: Coordinates, transit: Bool) -> Region? {
        let covering = regions.filter { r in
            guard let box = r.graph?.bounds ?? r.timetable?.pkg.bounds, box.count == 4 else { return false }
            let inside = { (c: Coordinates) in c.lng >= box[0] && c.lng <= box[2] && c.lat >= box[1] && c.lat <= box[3] }
            return inside(a) && inside(b)
        }
        return (transit ? covering.first { $0.timetable != nil } : covering.first { $0.graph != nil }) ?? covering.first
    }

    private struct StreetLeg {
        var points: [Coordinates]
        var distance: Double
        var duration: Double
        var instructions: [JSONValue]
        var structures: [JSONValue]?
    }

    /// A street route between two points, or a straight line on foot where no street reaches them.
    private static func streetLeg(_ graph: StreetGraph?, _ from: Coordinates, _ to: Coordinates, _ profile: StreetGraph.Profile) -> StreetLeg? {
        let straight = {
            let distance = meters(from, to) * detour
            return StreetLeg(points: [from, to], distance: distance, duration: distance / StreetRouter.speed(profile), instructions: [])
        }
        guard let graph, graph.contains(lng: from.lng, lat: from.lat) else { return profile == .walking ? straight() : nil }
        guard let a = graph.nearestNode(lng: from.lng, lat: from.lat, profile: profile),
              let b = graph.nearestNode(lng: to.lng, lat: to.lat, profile: profile)
        else { return profile == .walking ? straight() : nil }
        guard let path = StreetRouter.shortestPath(graph, from: a, to: b, profile: profile) else { return nil }
        let inner = StreetRouter.points(graph, path.steps).map { Coordinates(lat: $0[1], lng: $0[0]) }
        let snap = inner.isEmpty ? meters(from, to) : meters(from, inner[0]) + meters(to, inner[inner.count - 1])
        let distance = path.distance + snap
        let instructions: [JSONValue] = StreetRouter.maneuvers(graph, path, profile: profile).map { m in
            var row: [String: JSONValue] = ["type": .string(m.type), "text": .string(""), "coordinate": coordinate(Coordinates(lat: m.lat, lng: m.lng)),
                                            "distance": .number(m.distance), "duration": .number(m.duration)]
            if let modifier = m.modifier { row["modifier"] = .string(modifier) }
            if let street = m.streetName { row["streetName"] = .string(street) }
            return .object(row)
        }
        return StreetLeg(points: [from] + inner + [to], distance: distance, duration: distance / StreetRouter.speed(profile), instructions: instructions,
                         structures: graph.pathStructures(path.steps, approach: inner.first.map { meters(from, $0) } ?? 0))
    }

    private static func streetSegment(_ leg: StreetLeg, mode: String, start: Double, from: Coordinates, to: Coordinates) -> [String: JSONValue] {
        var result: [String: JSONValue] = ["segmentIndex": .number(0), "legIndex": .number(0), "mode": .string(mode),
         "start": .object(["location": coordinate(from), "type": .string("origin")]),
         "end": .object(["location": coordinate(to), "type": .string("destination")]),
         "startTime": .string(iso(start)), "endTime": .string(iso(start + leg.duration)),
         "duration": .number(leg.duration), "distance": .number(leg.distance),
         "geometry": .array(leg.points.map(coordinate)), "instructions": .array(leg.instructions)]
        if let structures = leg.structures { result["structures"] = .array(structures) }
        return result
    }

    private static func candidate(_ input: [[String: JSONValue]], requestId: String?, transfers: Int = 0, now: Date) -> [String: JSONValue] {
        var segments = input
        for i in segments.indices { segments[i]["segmentIndex"] = .number(Double(i)) }
        let start = epoch(segments[0]["startTime"]?.stringValue ?? "")
        let end = epoch(segments[segments.count - 1]["endTime"]?.stringValue ?? "")
        let distance = { (s: [String: JSONValue]) in s["distance"]?.numberValue ?? 0 }
        var trip: [String: JSONValue] = [
            "segments": .array(segments.map { .object($0) }),
            "tripStats": .object(["totalDuration": .number(end - start), "totalDistance": .number(segments.reduce(0) { $0 + distance($1) }),
                                  "totalWalkingDistance": .number(segments.filter { $0["mode"]?.stringValue == "walking" }.reduce(0) { $0 + distance($1) }),
                                  "totalTransfers": .number(Double(transfers))]),
            "earliestStartTime": .string(iso(start)), "latestEndTime": .string(iso(end)),
            "dataSources": .array([dataSource]), "generatedAt": .string(ISODate.format(now)),
        ]
        if let requestId { trip["requestId"] = .string(requestId) }
        return ["trip": .object(trip), "rank": .number(0),
                "score": .object(["overall": .number(0), "time": .number(0), "cost": .number(0), "comfort": .number(0),
                                  "environmental": .number(0), "safety": .number(0)])]
    }

    private static func bareHex(_ color: String?) -> JSONValue {
        guard let color else { return .null }
        let bare = color.hasPrefix("#") ? String(color.dropFirst()) : color
        return bare.isEmpty ? .null : .string(bare)
    }

    private static func rideSegment(_ tt: Timetable, pattern p: Int, run: Timetable.Run, from: Int, to: Int, depart: Double, arrive: Double) -> [String: JSONValue] {
        let pattern = tt.pkg.patterns[p]
        let route = tt.routes[pattern.route]
        let feed = tt.pkg.feeds[route.feed].id
        let stops: [[String: JSONValue]] = (from...to).enumerated().map { i, position in
            let s = tt.stops[tt.patternStops[p][position]]
            return ["id": .string("\(feed)_\(s.stopId)"), "name": .string(s.name), "location": coordinate(Coordinates(lat: s.lat, lng: s.lng)),
                    "arrivalTime": .string(iso(Double(tt.arrival(run, position)))),
                    "departureTime": .string(iso(Double(tt.departure(run, position)))), "stopSequence": .number(Double(i))]
        }
        let geometry = (from...to).map { tt.stops[tt.patternStops[p][$0]] }.map { Coordinates(lat: $0.lat, lng: $0.lng) }
        let distance = zip(geometry, geometry.dropFirst()).reduce(0) { $0 + meters($1.0, $1.1) }
        let color = bareHex(route.color), textColor = bareHex(route.textColor)
        let departureStop = stops[0], arrivalStop = stops[stops.count - 1]
        let shortName: JSONValue = route.shortName.isEmpty ? .null : .string(route.shortName)
        return [
            "segmentIndex": .number(0), "legIndex": .number(0), "mode": .string("transit"),
            "start": .object(["location": departureStop["location"]!, "type": .string("via"), "label": departureStop["name"]!]),
            "end": .object(["location": arrivalStop["location"]!, "type": .string("via"), "label": arrivalStop["name"]!]),
            "startTime": .string(iso(depart)), "endTime": .string(iso(arrive)), "duration": .number(arrive - depart),
            "distance": .number(distance), "geometry": .array(geometry.map(coordinate)), "instructions": .array([]),
            "details": .object(["transitDetails": .object([
                "route": .object(["id": .string(route.routeId), "shortName": shortName,
                                  "longName": route.longName.isEmpty ? .null : .string(route.longName),
                                  "type": .string(RouteType.plannerType(route.type)), "color": color, "textColor": textColor,
                                  "agency": .object(["id": .string(feed), "name": .string(route.agency ?? "")])]),
                "trip": .object(["id": .string(tt.pkg.trips[run.trip].tripId), "headsign": .string(pattern.headsign)]),
                "stops": .array(stops.map { .object($0) }), "departureStop": .object(departureStop), "arrivalStop": .object(arrivalStop),
                "headsign": .string(pattern.headsign), "shortName": shortName, "color": color, "textColor": textColor,
                "directionId": pattern.directionId.map { .string(String($0)) } ?? .null,
            ])]),
        ]
    }

    private static func stopPoint(_ tt: Timetable, _ stop: Int) -> Coordinates { Coordinates(lat: tt.stops[stop].lat, lng: tt.stops[stop].lng) }

    private static func location(_ segment: [String: JSONValue], _ end: String) -> Coordinates {
        let c = segment[end]?["location"]
        return Coordinates(lat: c?["lat"]?.numberValue ?? 0, lng: c?["lng"]?.numberValue ?? 0)
    }

    private static func timed(_ input: [String: JSONValue], start: Double, end: Double) -> [String: JSONValue] {
        var segment = input
        segment["waitSeconds"] = .number(max(0, end - start - (input["duration"]?.numberValue ?? 0)))
        segment["endTime"] = .string(iso(end))
        segment["duration"] = .number(end - start)
        return segment
    }

    private static func journeySegments(_ region: Region, _ journey: Raptor.Journey, from: Coordinates, to: Coordinates) -> [[String: JSONValue]] {
        let tt = region.timetable!
        var segments: [[String: JSONValue]] = []
        func walk(_ a: Coordinates, _ b: Coordinates, _ start: Double, _ end: Double) {
            guard let leg = streetLeg(region.graph, a, b, .walking), leg.distance >= 5 else { return }
            segments.append(timed(streetSegment(leg, mode: "walking", start: start, from: a, to: b), start: start, end: end))
        }
        for leg in journey.legs {
            switch leg {
            case .access(let stop, _, let depart, let arrive): walk(from, stopPoint(tt, stop), depart, arrive)
            case .egress(let stop, _, let depart, let arrive): walk(stopPoint(tt, stop), to, depart, arrive)
            case .transfer(let a, let b, _, let depart, let arrive): walk(stopPoint(tt, a), stopPoint(tt, b), depart, arrive)
            case .ride(let pattern, let run, let a, let b, let depart, let arrive):
                segments.append(rideSegment(tt, pattern: pattern, run: run, from: a, to: b, depart: depart, arrive: arrive))
            }
        }
        var i = segments.count - 1
        while i > 0 {
            let a = segments[i - 1], b = segments[i]
            if a["mode"]?.stringValue == "walking", b["mode"]?.stringValue == "walking", let leg = streetLeg(region.graph, location(a, "start"), location(b, "end"), .walking) {
                let start = epoch(a["startTime"]?.stringValue ?? ""), end = epoch(b["endTime"]?.stringValue ?? "")
                let merged = timed(streetSegment(leg, mode: "walking", start: start, from: location(a, "start"), to: location(b, "end")), start: start, end: end)
                segments.replaceSubrange(i - 1...i, with: [merged])
            }
            i -= 1
        }
        for i in segments.indices.dropLast() {
            let next = epoch(segments[i + 1]["startTime"]?.stringValue ?? ""), end = epoch(segments[i]["endTime"]?.stringValue ?? "")
            guard segments[i]["mode"]?.stringValue == "walking", next > end else { continue }
            segments[i]["waitSeconds"] = .number((segments[i]["waitSeconds"]?.numberValue ?? 0) + next - end)
            segments[i]["duration"] = .number((segments[i]["duration"]?.numberValue ?? 0) + next - end)
            segments[i]["endTime"] = .string(iso(next))
        }
        guard !segments.isEmpty else { return [] }
        if case .object(var start)? = segments[0]["start"] { start["type"] = .string("origin"); segments[0]["start"] = .object(start) }
        if case .object(var end)? = segments[segments.count - 1]["end"] { end["type"] = .string("destination"); segments[segments.count - 1]["end"] = .object(end) }
        return segments
    }

    /// Seconds of walking between a point and every stop within reach, in stop order.
    private static func stopsInReach(_ region: Region, _ point: Coordinates) -> [(stop: Int, seconds: Double)] {
        let tt = region.timetable!
        var reach: [(stop: Int, seconds: Double)] = []
        if let graph = region.graph, let stopNodes = region.stopNodes, graph.contains(lng: point.lng, lat: point.lat),
           let node = graph.nearestNode(lng: point.lng, lat: point.lat, profile: .walking) {
            let walking = StreetRouter.speed(.walking)
            let snap = StreetGraph.approxMeters(point.lng, point.lat, graph.nodeLng[node], graph.nodeLat[node]) / walking
            let times = StreetRouter.travelTimes(graph, from: node, profile: .walking, maxSeconds: maxAccessSeconds)
            for (stop, n) in stopNodes.enumerated() where n >= 0 {
                guard let t = times[n] else { continue }
                let stopSnap = StreetGraph.approxMeters(tt.stops[stop].lng, tt.stops[stop].lat, graph.nodeLng[n], graph.nodeLat[n]) / walking
                reach.append((stop, t + snap + stopSnap))
            }
            if !reach.isEmpty { return reach }
        }
        for (stop, s) in tt.stops.enumerated() {
            let seconds = PlaceIndex.approxMeters(point.lng, point.lat, s.lng, s.lat) * detour / StreetRouter.speed(.walking)
            if seconds <= maxAccessSeconds { reach.append((stop, seconds)) }
        }
        return reach
    }

    private static func transitCandidates(_ region: Region, _ request: Request, now: Date) -> [[String: JSONValue]] {
        let tt = region.timetable!
        let departAfter = request.departAfter.timeIntervalSince1970.rounded(.down)
        guard departAfter < Double(tt.end) else { return [] }
        let access = stopsInReach(region, request.origin), egress = stopsInReach(region, request.destination)
        guard !access.isEmpty, !egress.isEmpty else { return [] }
        var found: [Raptor.Journey] = []
        var after = departAfter
        for _ in 0..<transitOptions {
            let journeys = Raptor.plan(tt, .init(access: access, egress: egress, departAfter: after))
            let pick = journeys.reduce(nil as Raptor.Journey?) { best, j in
                guard let best else { return j }
                return j.arrive < best.arrive - 5 * 60 * Double(j.rides - best.rides) ? j : best
            }
            guard let pick, let firstRide = pick.firstRide else { break }
            if !found.contains(where: { $0.firstRide?.depart == firstRide.depart }) { found.append(pick) }
            var accessSeconds = 0.0
            if case .access(_, let seconds, _, _) = pick.legs[0] { accessSeconds = seconds }
            after = firstRide.depart - accessSeconds + 60
        }
        let worth = found.enumerated().filter { i, j in
            !found.enumerated().contains { k, o in k != i && o.arrive <= j.arrive && o.depart > j.depart }
        }.map(\.element)
        return worth.compactMap { j in
            let segments = journeySegments(region, j, from: request.origin, to: request.destination)
            return segments.isEmpty ? nil : candidate(segments, requestId: request.requestId, transfers: max(0, j.rides - 1), now: now)
        }
    }

    /// The planner's answer, or nil when no saved area covers both ends.
    static func plan(_ regions: [Region], _ request: Request, now: Date = .now) -> JSONValue? {
        let started = Date()
        let mode = request.selectedMode
        let wantTransit = mode == "transit" || mode == "multi"
        guard let region = region(regions, request.origin, request.destination, transit: wantTransit) else { return nil }
        let start = request.departAfter.timeIntervalSince1970
        var trips: [[String: JSONValue]] = []
        if wantTransit, region.timetable != nil { trips += transitCandidates(region, request, now: now) }
        let straight = meters(request.origin, request.destination)
        if mode == "walking" || (mode == "multi" && straight < walkLimitMetres) || (mode == "transit" && trips.isEmpty),
           let walk = streetLeg(region.graph, request.origin, request.destination, .walking) {
            trips.append(candidate([streetSegment(walk, mode: "walking", start: start, from: request.origin, to: request.destination)],
                                   requestId: request.requestId, now: now))
        }
        if mode == "biking" || mode == "multi", region.graph != nil,
           let ride = streetLeg(region.graph, request.origin, request.destination, .cycling) {
            trips.append(candidate([streetSegment(ride, mode: "biking", start: start, from: request.origin, to: request.destination)],
                                   requestId: request.requestId, now: now))
        }
        let end = { (t: [String: JSONValue]) in epoch(t["trip"]?["latestEndTime"]?.stringValue ?? "") }
        trips = trips.enumerated().sorted { a, b in
            end(a.element) != end(b.element) ? end(a.element) < end(b.element) : a.offset < b.offset
        }.map(\.element)
        for i in trips.indices {
            trips[i]["rank"] = .number(Double(i + 1))
            if case .object(var score)? = trips[i]["score"] {
                score["overall"] = .number(1 / Double(i + 1))
                score["time"] = .number(1 / Double(i + 1))
                trips[i]["score"] = .object(score)
            }
        }
        return .object([
            "trips": .array(trips.map { .object($0) }),
            "metadata": .object(["totalCandidatesGenerated": .number(Double(trips.count)),
                                 "processingTime": .number(Date().timeIntervalSince(started) * 1000),
                                 "dataSourcesUsed": .array([dataSource]), "providers": .array([.string(PackagePlaceMapping.sourceId)])]),
        ])
    }
}
