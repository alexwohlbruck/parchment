import Foundation
import ParchmentKit

// The web's lib/directions/route-profile-colors.ts and server/src/lib/directions/bike-suitability.ts: what colour a
// route edge takes when the trip is coloured by surface, incline, comfort or bike infrastructure.

nonisolated enum RouteProfile: String, CaseIterable, Sendable {
    case stress, infrastructure, surface, incline

    var labelKey: String { "directions.colorBy.profiles.\(rawValue)" }

    /// Which travel modes the profile covers, in menu order (`PROFILE_TABS`).
    var modes: [String] {
        switch self {
        case .stress, .infrastructure: ["cycling"]
        case .surface: ["cycling", "walking", "driving"]
        case .incline: ["cycling", "walking"]
        }
    }
}

nonisolated struct ProfileCategory: Equatable, Sendable {
    var labelKey: String
    var color: String
    /// The darker variant for the map's case line.
    var caseColor: String
    var group: String
}

nonisolated enum RouteProfileColors {
    static let unknown = ProfileCategory(labelKey: "directions.colorBy.unknown", color: "#c1a57b", caseColor: "#a18559", group: "unknown")

    private static func category(_ label: String, _ color: String, _ caseColor: String, _ group: String) -> ProfileCategory {
        ProfileCategory(labelKey: label, color: color, caseColor: caseColor, group: group)
    }

    static let surface: [String: ProfileCategory] = [
        "paved_smooth": category("directions.colorBy.surface.paved", "#7ca06a", "#426330", "paved"),
        "paved": category("directions.colorBy.surface.paved", "#7ca06a", "#426330", "paved"),
        "paved_rough": category("directions.colorBy.surface.roughPaved", "#e97f00", "#a54100", "rough"),
        "compacted": category("directions.colorBy.surface.compacted", "#e97f00", "#a54100", "rough"),
        "gravel": category("directions.colorBy.surface.gravel", "#f86f3b", "#b12b00", "unpaved"),
        "dirt": category("directions.colorBy.surface.dirt", "#f86f3b", "#b12b00", "unpaved"),
        "path": category("directions.colorBy.surface.path", "#b33c2c", "#761408", "trail"),
        "impassable": category("directions.colorBy.surface.impassable", "#b33c2c", "#761408", "trail"),
        "unknown": unknown,
    ]

    static let incline: [String: ProfileCategory] = [
        "steep_up": category("directions.colorBy.incline.steepUp", "#b33c2c", "#761408", "steep_up"),
        "moderate_up": category("directions.colorBy.incline.up", "#f86f3b", "#b12b00", "moderate_up"),
        "gentle_up": category("directions.colorBy.incline.gentleUp", "#e97f00", "#a54100", "gentle_up"),
        "flat": category("directions.colorBy.incline.flat", "#a3c095", "#7ca06a", "flat"),
        "gentle_down": category("directions.colorBy.incline.gentleDown", "#7ca06a", "#426330", "gentle_down"),
        "moderate_down": category("directions.colorBy.incline.down", "#426330", "#314d21", "moderate_down"),
        "steep_down": category("directions.colorBy.incline.steepDown", "#314d21", "#223815", "steep_down"),
        "unknown": unknown,
    ]

    private static func suitability(_ label: String, _ group: String, _ score: Double) -> ProfileCategory {
        category(label, BikeSuitability.color(score), BikeSuitability.color(score, darken: 0.35), group)
    }

    static let stress: [String: ProfileCategory] = [
        "very_high": suitability("directions.colorBy.stress.veryComfortable", "very_high", 90),
        "high": suitability("directions.colorBy.stress.comfortable", "high", 72),
        "moderate": suitability("directions.colorBy.stress.moderate", "moderate", 57),
        "low": suitability("directions.colorBy.stress.stressful", "low", 40),
        "very_low": suitability("directions.colorBy.stress.veryStressful", "very_low", 15),
        "unknown": unknown,
    ]

    static let infrastructure: [String: ProfileCategory] = [
        "path": category("directions.colorBy.infrastructure.path", "#1f8a5b", "#0f5536", "path"),
        "protected": category("directions.colorBy.infrastructure.protected", "#2fa36f", "#17673f", "protected"),
        "lane": category("directions.colorBy.infrastructure.lane", "#62c08f", "#2f7f55", "lane"),
        "shared": category("directions.colorBy.infrastructure.shared", "#a3cdb6", "#5d8a72", "shared"),
        "none": category("directions.colorBy.infrastructure.none", "#8f969c", "#565c61", "none"),
        "unknown": unknown,
    ]

    private static let facilityGroups: [String: String] = [
        "path": "path", "track": "protected", "cyclestreet": "protected", "buffered_lane": "lane", "lane": "lane",
        "shared_path": "shared", "busway": "shared", "advisory": "shared", "shoulder": "shared", "sharrow": "shared", "none": "none",
    ]

    static func inclineCategory(_ slope: Double?) -> ProfileCategory {
        guard let slope else { return incline["unknown"]! }
        let key = switch slope {
        case 8...: "steep_up"
        case 4...: "moderate_up"
        case 1...: "gentle_up"
        case _ where slope > -1: "flat"
        case _ where slope > -4: "gentle_down"
        case _ where slope > -8: "moderate_down"
        default: "steep_down"
        }
        return incline[key]!
    }

    /// GraphHopper's `bike_priority` (higher is friendlier); a push is always the worst band.
    static func stressCategory(_ bikePriority: Double?, getOffBike: Bool?) -> ProfileCategory {
        if getOffBike == true { return stress["very_low"]! }
        guard let p = bikePriority else { return stress["unknown"]! }
        let key = p >= 1.2 ? "very_high" : p >= 1.0 ? "high" : p >= 0.9 ? "moderate" : p >= 0.7 ? "low" : "very_low"
        return stress[key]!
    }

    /// A suitability score's band, drawn in the score's own colour as on the map layer.
    static func suitabilityCategory(_ score: Double) -> ProfileCategory {
        let band = score >= 80 ? "very_high" : score >= 65 ? "high" : score >= 50 ? "moderate" : score >= 30 ? "low" : "very_low"
        var category = stress[band]!
        category.color = BikeSuitability.color(score)
        category.caseColor = BikeSuitability.color(score, darken: 0.35)
        return category
    }

    static func category(_ profile: RouteProfile, _ edge: RouteEdgeSegment) -> ProfileCategory {
        switch profile {
        case .surface: surface[edge.surface?.nilIfEmpty ?? "unknown"] ?? unknown
        case .incline: inclineCategory(edge.averageSlope)
        case .stress: edge.bikeSuitability.map(suitabilityCategory) ?? stressCategory(edge.bikePriority, getOffBike: edge.getOffBike)
        case .infrastructure: infrastructure[facilityGroups[edge.bikeFacility ?? ""] ?? "unknown"]!
        }
    }

    /// The edge's colour, or `fallback` where its category is unknown.
    static func color(_ profile: RouteProfile, _ edge: RouteEdgeSegment, fallback: String? = nil) -> String {
        let category = category(profile, edge)
        if let fallback, category.group == "unknown" { return fallback }
        return category.color
    }

    static func caseColor(_ profile: RouteProfile, _ edge: RouteEdgeSegment, fallback: String? = nil) -> String {
        let category = category(profile, edge)
        if let fallback, category.group == "unknown" { return fallback }
        return category.caseColor
    }
}

/// The bike suitability ramp the map layer draws, so a street reads the same colour on the route.
nonisolated enum BikeSuitability {
    /// Score, hue, saturation %, lightness %: red at 0 through green at 100.
    private static let stops: [(score: Double, h: Double, s: Double, l: Double)] = [
        (0, 358, 78, 46), (30, 14, 88, 52), (50, 34, 96, 52), (65, 50, 96, 50), (80, 88, 62, 44), (100, 142, 64, 34),
    ]

    /// The colour a score is drawn in, interpolated in RGB as MapLibre does; `darken` (0–1) for a casing.
    static func color(_ score: Double, darken: Double = 0) -> String {
        let x = max(0, min(100, score))
        let i = max(0, (stops.firstIndex { $0.score >= x } ?? -1) - 1)
        let a = stops[i], b = stops[min(i + 1, stops.count - 1)]
        let t = b.score == a.score ? 0 : (x - a.score) / (b.score - a.score)
        let ca = rgb(a.h, a.s, a.l), cb = rgb(b.h, b.s, b.l)
        let mixed = zip(ca, cb).map { Int((((Double($0) + Double($1 - $0) * t) * (1 - darken))).rounded()) }
        return "#" + mixed.map { String(format: "%02x", $0) }.joined()
    }

    private static func rgb(_ h: Double, _ s: Double, _ l: Double) -> [Int] {
        let s = s / 100, l = l / 100
        let a = s * min(l, 1 - l)
        func f(_ n: Double) -> Int {
            let k = (n + h / 30).truncatingRemainder(dividingBy: 12)
            return Int(((l - a * max(-1, min(k - 3, 9 - k, 1))) * 255).rounded())
        }
        return [f(0), f(8), f(4)]
    }
}

nonisolated struct ProfileStat: Equatable, Sendable {
    var key: String
    var labelKey: String
    var color: String
    var percentage: Int
}

/// The web's lib/directions/route-profile-stats.ts.
nonisolated enum RouteProfileStats {
    /// Share of distance in each of a profile's categories, largest first.
    static func stats(_ edges: [RouteEdgeSegment], _ profile: RouteProfile) -> [ProfileStat] {
        var totals: [(group: String, distance: Double, labelKey: String, color: String)] = []
        var total = 0.0
        for edge in edges {
            let category = RouteProfileColors.category(profile, edge)
            let distance = edge.endDistance - edge.startDistance
            total += distance
            if let i = totals.firstIndex(where: { $0.group == category.group }) {
                totals[i].distance += distance
            } else {
                totals.append((category.group, distance, category.labelKey, category.color))
            }
        }
        guard total != 0 else { return [] }
        return totals
            .map { ProfileStat(key: $0.group, labelKey: $0.labelKey, color: $0.color, percentage: Int(($0.distance / total * 100).rounded())) }
            .filter { $0.percentage > 0 }
            .enumerated().sorted { $0.element.percentage != $1.element.percentage ? $0.element.percentage > $1.element.percentage : $0.offset < $1.offset }
            .map(\.element)
    }

    /// One line for a profile's stats: its main category, or that it is mixed.
    static func summary(_ stats: [ProfileStat], _ profile: RouteProfile, translate: (String, [String: Any]) -> String = { t($0, $1) }) -> String {
        guard let top = stats.first else { return "" }
        func label(_ stat: ProfileStat) -> String { translate(stat.labelKey, [:]) }
        if top.percentage >= 90 { return label(top) }
        if top.percentage >= 65 { return translate("directions.colorBy.mostly", ["label": label(top).lowercased()]) }
        if stats.count == 2, stats[1].percentage >= 25 {
            return translate("directions.colorBy.pair", ["first": label(top), "second": label(stats[1]).lowercased()])
        }
        return translate("directions.colorBy.mixed.\(profile.rawValue)", [:])
    }
}

nonisolated struct GradientStop: Equatable, Sendable {
    var fraction: Double
    var color: String
}

/// The web's lib/directions/route-gradient.ts: a coloured segment's `line-gradient` stops, blending over about 10 m at
/// each colour change, strictly ascending.
nonisolated enum RouteGradient {
    static func stops(_ edges: [RouteEdgeSegment], total: Double, profile: RouteProfile, fallback: String, useCase: Bool) -> [GradientStop] {
        let flat = [GradientStop(fraction: 0, color: fallback), GradientStop(fraction: 1, color: fallback)]
        guard total != 0 else { return flat }
        let halfT = min(0.004, (10 / total) / 2)
        var spans: [(start: Double, end: Double, color: String)] = []
        for edge in edges {
            let s = max(0, min(1, edge.startDistance / total)), e = max(0, min(1, edge.endDistance / total))
            guard s < e else { continue }
            let color = useCase
                ? RouteProfileColors.caseColor(profile, edge, fallback: fallback)
                : RouteProfileColors.color(profile, edge, fallback: fallback)
            let previousEnd = spans.last?.end ?? 0
            if s > previousEnd + 1e-9 { spans.append((previousEnd, s, fallback)) }
            spans.append((s, e, color))
        }
        guard let last = spans.last else { return flat }
        if last.end < 1 - 1e-9 { spans.append((last.end, 1, fallback)) }

        var raw: [GradientStop] = []
        for (i, span) in spans.enumerated() {
            if i == 0 {
                raw.append(GradientStop(fraction: 0, color: span.color))
            } else if spans[i - 1].color != span.color {
                raw.append(GradientStop(fraction: max(raw.last?.fraction ?? 0, span.start - halfT), color: spans[i - 1].color))
                raw.append(GradientStop(fraction: min(1, span.start + halfT), color: span.color))
            }
        }
        if (raw.last?.fraction ?? 0) < 1 || raw.isEmpty { raw.append(GradientStop(fraction: 1, color: spans.last!.color)) }

        var out: [GradientStop] = []
        var lastFraction = -1.0
        for stop in raw {
            var fraction = stop.fraction
            if fraction <= lastFraction { fraction = lastFraction + 1e-6 }
            fraction = min(1, fraction)
            if fraction <= lastFraction { continue }
            out.append(GradientStop(fraction: fraction, color: stop.color))
            lastFraction = fraction
        }
        return out.count < 2 ? flat : out
    }
}
