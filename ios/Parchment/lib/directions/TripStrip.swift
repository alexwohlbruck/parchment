import Foundation
import ParchmentKit

// The web's lib/directions/trip-strip.ts: a trip laid out along its timeline, one bar per leg, and the ground the
// traveller climbs on the legs they power.

nonisolated struct StripPoint: Equatable, Sendable {
    var lat: Double
    var lng: Double
    var elevation: Double?
}

nonisolated struct StripSegment: Equatable, Sendable {
    var mode: String
    var startTime: Date
    var endTime: Date
    var duration: Double
    var waitSeconds: Double?
    var distance: Double?
    var lineColor: String?
    var geometry: [StripPoint] = []
    var totalElevationGain: Double?
    var hazards: [RouteHazard] = []
    var edgeSegments: [RouteEdgeSegment] = []
}

nonisolated struct StripLeg: Equatable, Sendable {
    var index: Int
    var mode: String
    var lineColor: String?
    /// Start, end of the moving part, and end including any wait, as fractions of the trip.
    var x0: Double
    var x1: Double
    var xEnd: Double
}

nonisolated struct StripProfile: Equatable, Sendable {
    var index: Int
    /// x along the strip and y in 0–1, 1 the highest ground on the trip.
    var points: [(x: Double, y: Double)]

    static func == (a: StripProfile, b: StripProfile) -> Bool {
        a.index == b.index && a.points.count == b.points.count && zip(a.points, b.points).allSatisfy { $0.x == $1.x && $0.y == $1.y }
    }
}

nonisolated struct StripMarker: Equatable, Sendable {
    var index: Int
    var x: Double
    var kind: String
}

nonisolated struct TripStripModel: Equatable, Sendable {
    var legs: [StripLeg] = []
    var profiles: [StripProfile] = []
    var markers: [StripMarker] = []
}

nonisolated struct ColorRun: Equatable, Sendable {
    var x0: Double
    var x1: Double
    var color: String
}

nonisolated enum TripStrip {
    /// Less climbing than this across the trip, and the profile is a flat line not worth the room.
    static let minProfileGainMeters = 10.0
    /// The profile never stretches less height than this, so a gentle street doesn't read as a mountain.
    private static let minProfileRangeMeters = 15.0
    /// A walk across a station forecourt has no hill worth drawing, and its elevation data is often noise.
    private static let minProfileSeconds = 180.0
    private static let smoothWindow = 5
    private static let samplesPerWidth = 140.0

    static func selfPowered(_ mode: String) -> Bool { mode == "walking" || mode == "cycling" || mode == "biking" }

    private static func profiled(_ s: StripSegment) -> Bool {
        selfPowered(s.mode) && s.duration - (s.waitSeconds ?? 0) >= minProfileSeconds
    }

    private typealias Track = [(d: Double, e: Double)]

    private static func elevationTrack(_ geometry: [StripPoint]) -> Track {
        var track: Track = []
        var d = 0.0
        for (i, p) in geometry.enumerated() {
            if i > 0 { d += GeoLine.haversineMeters(geometry[i - 1].lat, geometry[i - 1].lng, p.lat, p.lng) }
            if let e = p.elevation { track.append((d, e)) }
        }
        return track
    }

    private static func smooth(_ track: Track) -> Track {
        let half = smoothWindow / 2
        return track.indices.map { i in
            let window = track[max(0, i - half)...min(track.count - 1, i + half)]
            return (track[i].d, window.reduce(0) { $0 + $1.e } / Double(window.count))
        }
    }

    /// Elevation at distance `d`, interpolated along an ordered track.
    private static func sample(_ track: Track, _ d: Double) -> Double {
        guard let after = track.firstIndex(where: { $0.d >= d }) else { return track.last!.e }
        if after == 0 { return track[0].e }
        let a = track[after - 1], b = track[after]
        let span = b.d - a.d
        return a.e + ((d - a.d) / (span == 0 ? 1 : span)) * (b.e - a.e)
    }

    /// Earliest start to latest end: live re-timing can leave segments out of clock order.
    static func span(_ segments: [StripSegment]) -> (start: Date, end: Date) {
        (segments.map(\.startTime).min() ?? .distantPast, segments.map(\.endTime).max() ?? .distantPast)
    }

    static func model(_ segments: [StripSegment]) -> TripStripModel {
        guard !segments.isEmpty else { return TripStripModel() }
        let (t0, end) = span(segments)
        let total = end.timeIntervalSince(t0)
        let spanSeconds = total == 0 ? 0.001 : total
        let at = { (date: Date) in date.timeIntervalSince(t0) / spanSeconds }

        let legs = segments.enumerated().map { index, segment in
            let x0 = at(segment.startTime), xEnd = at(segment.endTime)
            let moving = max(0, segment.duration - (segment.waitSeconds ?? 0)) / spanSeconds
            return StripLeg(index: index, mode: segment.mode, lineColor: segment.lineColor, x0: x0, x1: min(xEnd, x0 + moving), xEnd: xEnd)
        }

        let markers = segments.enumerated().flatMap { index, segment -> [StripMarker] in
            guard selfPowered(segment.mode), let distance = segment.distance, distance != 0 else { return [] }
            let leg = legs[index]
            return LegHeadsUp.hazards(mode: segment.mode, segment.hazards).map {
                StripMarker(index: index, x: leg.x0 + ($0.startDistance / distance) * (leg.x1 - leg.x0), kind: $0.kind)
            }
        }

        let gain = segments.reduce(0) { $0 + (profiled($1) ? $1.totalElevationGain ?? 0 : 0) }
        guard gain >= minProfileGainMeters else { return TripStripModel(legs: legs, markers: markers) }

        let tracks = segments.map { profiled($0) ? smooth(elevationTrack($0.geometry)) : [] }
        let all = tracks.flatMap { $0.map(\.e) }
        guard let lo = all.min(), let hi = all.max() else { return TripStripModel(legs: legs, markers: markers) }
        let range = max(hi - lo, minProfileRangeMeters)

        let profiles = tracks.enumerated().compactMap { index, track -> StripProfile? in
            guard track.count >= 2 else { return nil }
            let leg = legs[index]
            let length = track.last!.d
            let n = max(6, Int(((leg.x1 - leg.x0) * samplesPerWidth).rounded()))
            let points = (0...n).map { k -> (x: Double, y: Double) in
                let f = Double(k) / Double(n)
                return (leg.x0 + f * (leg.x1 - leg.x0), (sample(track, f * length) - lo) / range)
            }
            return StripProfile(index: index, points: points)
        }
        return TripStripModel(legs: legs, profiles: profiles, markers: markers)
    }

    /// Where on the strip a traveller `offset` metres into segment `index` is.
    static func x(_ model: TripStripModel, _ segments: [StripSegment], index: Int, offset: Double) -> Double {
        guard index < model.legs.count else { return 0 }
        let leg = model.legs[index]
        let f = segments[index].distance.flatMap { $0 != 0 ? min(1, max(0, offset / $0)) : nil } ?? 0
        return leg.x0 + f * (leg.x1 - leg.x0)
    }

    /// Whether a leg can be coloured by `profile`: a leg on foot or bike, of a mode the profile covers, with edge data.
    static func canColorBy(_ segment: StripSegment, _ profile: RouteProfile) -> Bool {
        selfPowered(segment.mode) && !segment.edgeSegments.isEmpty && profile.modes.contains(TravelMode.canonical(segment.mode))
    }

    /// The profiles at least one leg of the trip can be coloured by, in menu order.
    static func profiles(_ segments: [StripSegment]) -> [RouteProfile] {
        RouteProfile.allCases.filter { profile in segments.contains { canColorBy($0, profile) } }
    }

    /// A leg's stretches by `profile` colour, as strip fractions; neighbouring edges of one colour are merged.
    static func colorRuns(_ segment: StripSegment, _ leg: StripLeg, _ profile: RouteProfile) -> [ColorRun] {
        guard let distance = segment.distance.flatMap({ $0 != 0 ? $0 : nil }) ?? segment.edgeSegments.last?.endDistance, distance != 0,
              canColorBy(segment, profile)
        else { return [] }
        let x = { (d: Double) in leg.x0 + min(1, max(0, d / distance)) * (leg.x1 - leg.x0) }
        var runs: [ColorRun] = []
        for edge in segment.edgeSegments {
            let color = RouteProfileColors.color(profile, edge)
            if runs.last?.color == color { runs[runs.count - 1].x1 = x(edge.endDistance) } else {
                runs.append(ColorRun(x0: x(edge.startDistance), x1: x(edge.endDistance), color: color))
            }
        }
        return runs
    }

    /// Space kept on each side of the live marker's centre.
    static let markerClearance: Double = 9

    /// Where a ride's bullet starts on the bar: at its boarding point, slid past the live marker while the marker would
    /// cover it; nil when the ride is too short to hold it past the marker.
    static func badgeLeading(rideStart: Double, rideEnd: Double, width: Double, marker: Double?) -> Double? {
        guard let marker else { return rideStart }
        let clear = (marker - markerClearance)...(marker + markerClearance)
        if rideStart + width < clear.lowerBound || rideStart > clear.upperBound { return rideStart }
        let after = clear.upperBound
        return after + width <= max(rideEnd, rideStart + width) ? after : nil
    }
}
