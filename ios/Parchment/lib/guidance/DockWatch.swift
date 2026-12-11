import Foundation
import ParchmentKit

// The web's `lib/guidance/dock-watch.ts`: is the bike share station a trip depends on likely to have a bike (or a
// free dock) when the rider gets there? Times are seconds, where the web uses milliseconds.

/// The server's `lib/transit/dock-alternatives.ts` `DockNeed`.
nonisolated enum DockNeed: String, Codable, Equatable, Sendable {
    case dock, bike
}

/// The server's `lib/transit/dock-alternatives.ts` `DockAlternative`.
nonisolated struct DockAlternative: Codable, Equatable, Sendable {
    var stationId: String
    var name: String
    var location: Coordinates
    var available: Int
    /// Metres from the station being replaced.
    var fromOriginal: Double
    /// Metres to where the traveller is ultimately going, when given.
    var toTarget: Double?
}

nonisolated enum DockRisk: String, Equatable, Sendable {
    case ok
    case atRisk = "at-risk"
    case gone
}

nonisolated struct DockSample: Equatable, Sendable {
    var t: Double
    var available: Int
}

nonisolated struct WatchedDock: Equatable, Sendable {
    /// The segment ending at the station; it and the next are replanned on a switch.
    var boundary: Int
    var need: DockNeed
    var location: Coordinates
    var name: String?
}

nonisolated struct StationSwitch: Equatable, Sendable {
    var name: String
    var location: Coordinates
}

nonisolated struct StationOption: Equatable, Sendable, Identifiable {
    var id: String
    var name: String
    var location: Coordinates
    var available: Int
    var walkSeconds: Double
}

nonisolated enum DockWatch {
    /// Fewer than this at arrival is cutting it close.
    static let dockMin = 3
    private static let trendSamples = 5
    private static let nearMeters = 1000.0
    private static let nearSeconds = 300.0
    /// How long the station picker waits for a tap before taking the best station.
    static let autoPickSeconds = 10.0
    /// Streets add this much to the straight line between a station and where the rider walks.
    private static let walkDetour = 1.3

    private static func isSharedRide(_ s: TimelineSegment?) -> Bool {
        guard let s else { return false }
        return (s.mode == "cycling" || s.mode == "biking") && s.ownership == "shared"
    }

    /// The station that matters from the segment the rider is on: the dock while riding, the bike while walking to it.
    static func watchedDock(_ segments: [TimelineSegment], current: Int) -> WatchedDock? {
        guard segments.indices.contains(current) else { return nil }
        let here = segments[current]
        let next = segments.indices.contains(current + 1) ? segments[current + 1] : nil
        if isSharedRide(here) {
            guard let end = here.geometry.last else { return nil }
            return WatchedDock(boundary: current, need: .dock, location: end, name: here.sharedMobilityDetails?["toStationName"]?.stringValue)
        }
        if here.mode == "walking", let next, isSharedRide(next) {
            guard let start = next.geometry.first else { return nil }
            return WatchedDock(boundary: current, need: .bike, location: start, name: next.sharedMobilityDetails?["stationName"]?.stringValue)
        }
        return nil
    }

    /// Availability at `at` from a least-squares line through the latest samples, never below zero.
    static func projectAvailability(_ samples: [DockSample], at: Double) -> Double {
        let recent = samples.suffix(trendSamples)
        guard let last = recent.last else { return 0 }
        guard recent.count >= 2 else { return Double(last.available) }
        let n = Double(recent.count)
        let meanT = recent.reduce(0) { $0 + $1.t } / n
        let meanN = recent.reduce(0) { $0 + Double($1.available) } / n
        let sxx = recent.reduce(0) { $0 + ($1.t - meanT) * ($1.t - meanT) }
        let slope = sxx > 0 ? recent.reduce(0) { $0 + ($1.t - meanT) * (Double($1.available) - meanN) } / sxx : 0
        return max(0, Double(last.available) + slope * (at - last.t))
    }

    static func risk(_ samples: [DockSample], eta: Double) -> DockRisk {
        guard let last = samples.last else { return .ok }
        if last.available == 0 { return .gone }
        return projectAvailability(samples, at: eta) < Double(dockMin) ? .atRisk : .ok
    }

    /// Seconds between checks: more often once the station is close.
    static func pollInterval(distanceM: Double, etaSec: Double) -> Double {
        distanceM < nearMeters || etaSec < nearSeconds ? 30 : 60
    }

    /// The leg after switching stations: both segments meeting at the old one are replanned around the new, each
    /// with its server segment (`intoStation`, `outOfStation`) merged over it.
    static func switchStation(
        _ segments: [TimelineSegment],
        boundary: Int,
        intoStation: [String: JSONValue],
        outOfStation: [String: JSONValue],
        station: StationSwitch
    ) -> [TimelineSegment] {
        guard boundary >= 0, segments.indices.contains(boundary + 1) else { return segments }
        func replanned(_ segment: TimelineSegment, _ fresh: [String: JSONValue], renaming key: String) -> TimelineSegment {
            var merged = Reroute.merge(segment, fresh)
            if case .object(var details)? = segment.sharedMobilityDetails {
                details[key] = .string(station.name)
                merged.sharedMobilityDetails = .object(details)
            } else {
                merged.sharedMobilityDetails = segment.sharedMobilityDetails
            }
            return merged
        }
        return [
            replanned(segments[boundary], intoStation, renaming: "toStationName"),
            replanned(segments[boundary + 1], outOfStation, renaming: "stationName"),
        ] + segments[(boundary + 2)...]
    }

    /// Stations to switch to, shortest walk first: from the dock on to where the leg goes when dropping off, from the
    /// rider to the station when picking up.
    static func stationOptions(_ alternatives: [DockAlternative], need: DockNeed, rider: Coordinates?) -> [StationOption] {
        let walkSpeed = ModeProfile.of("walking").baseSpeed
        return alternatives
            .map { a in
                let meters = need == .dock ? a.toTarget ?? a.fromOriginal : rider.map { Geodesy.distanceMeters($0, a.location) } ?? a.fromOriginal
                return StationOption(id: a.stationId, name: a.name, location: a.location, available: a.available, walkSeconds: meters * walkDetour / walkSpeed)
            }
            .sorted { $0.walkSeconds < $1.walkSeconds }
    }
}
