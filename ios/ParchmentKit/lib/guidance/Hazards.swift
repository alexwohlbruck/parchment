import Foundation

/// The web's `lib/guidance/hazards.ts`: which hazards ahead earn a spoken alert and a banner chip.
public nonisolated enum Hazards {
    /// Worth a spoken alert and a banner chip; lights and signs show only on the map.
    public static let alertKinds: Set<String> = [
        "crosswalk", "uncontrolled_crossing", "rail_crossing", "ford", "sharp_curve", "steep_grade", "steps", "dismount",
        "shared_space", "tram_tracks", "tram_crossing", "unlit", "flood_prone", "icy_bridge", "school_zone", "no_sidewalk",
        "low_clearance", "speed_camera", "movable_bridge", "bike_lane_end", "bike_lane_start", "bike_track_start", "hazard",
    ]

    public static let alertLeadSec = 12.0
    public static let minAlertMeters = 40.0
    /// A crosswalk, or a stretch to push the bike, this soon after a turn belongs to the turn's prompt instead.
    public static let turnHazardMeters = 30.0
    public static let turnKinds: Set<String> = ["crosswalk", "dismount"]
    /// Pushing for less than this, over a crosswalk or a curb cut, isn't worth a word.
    public static let minDismountMeters = 20.0
    /// The push off a turn can start at the curb just short of the turn's point.
    public static let dismountLeadMeters = 5.0

    public static func isAlertable(_ hazard: NavHazard) -> Bool {
        guard alertKinds.contains(hazard.kind) else { return false }
        if hazard.kind == "dismount" { return (hazard.endDistance ?? hazard.startDistance) - hazard.startDistance >= minDismountMeters }
        // A crosswalk at a light is covered by the light.
        return hazard.kind != "crosswalk" || hazard.severity == "high"
    }

    public static func alertDistance(_ speed: Double) -> Double {
        max(minAlertMeters, speed * alertLeadSec)
    }

    /// The crosswalk just past a turn, which drivers cross while turning.
    public static func crosswalkAfter(_ route: NavRoute, _ step: NavStep) -> NavHazard? {
        route.hazards.first {
            $0.kind == "crosswalk" && $0.startDistance >= step.startDistance && $0.startDistance - step.startDistance <= turnHazardMeters
        }
    }

    public static func isAtTurn(_ route: NavRoute, _ hazard: NavHazard) -> Bool {
        let lead = hazard.kind == "dismount" ? dismountLeadMeters : 0
        return turnKinds.contains(hazard.kind) && route.steps.contains {
            $0.index > 0 && hazard.startDistance >= $0.startDistance - lead && hazard.startDistance - $0.startDistance <= turnHazardMeters
        }
    }

    /// The nearest alertable hazard ahead, if it's within warning range.
    public static func upcomingHazard(_ route: NavRoute, s: Double, speed: Double) -> (hazard: NavHazard, distance: Double)? {
        let range = alertDistance(speed)
        for hazard in route.hazards {
            let distance = hazard.startDistance - s
            if distance < 0 { continue }
            if distance > range { return nil }
            if isAlertable(hazard) && !isAtTurn(route, hazard) { return (hazard, distance) }
        }
        return nil
    }

    /// Hazards grouped by kind, most common first, for a trip's summary line.
    public static func hazardCounts(_ hazards: [RouteHazard]) -> [(kind: String, count: Int)] {
        var counts: [(kind: String, count: Int)] = []
        for hazard in hazards {
            if let i = counts.firstIndex(where: { $0.kind == hazard.kind }) { counts[i].count += 1 } else { counts.append((hazard.kind, 1)) }
        }
        return counts.enumerated().sorted { $0.element.count != $1.element.count ? $0.element.count > $1.element.count : $0.offset < $1.offset }
            .map(\.element)
    }
}
