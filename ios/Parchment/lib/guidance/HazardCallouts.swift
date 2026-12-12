import Foundation
import ParchmentKit

// The web's `lib/guidance/hazard-callouts.ts`: how hazards ahead show on the map. Lights, stops and rail crossings are
// plain signs on the route, the other alertable kinds bubbles, both clear of the next turn's.

nonisolated enum HazardTone: String, Equatable, Sendable {
    case caution, danger

    init(kind: String) {
        self = HazardCallouts.dangerKinds.contains(kind) ? .danger : .caution
    }
}

nonisolated enum HazardSignKind: String, CaseIterable, Sendable {
    case trafficSignals = "traffic_signals", railCrossing = "rail_crossing", stop, giveWay = "give_way"
}

nonisolated struct HazardCallout: Equatable, Sendable {
    var hazard: NavHazard
    var tone: HazardTone
    /// Icon only: every bubble but the nearest.
    var compact: Bool
}

extension HazardTone {
    /// `HAZARD_TONE_COLORS`, as `#rrggbb`.
    var colors: (background: String, foreground: String) {
        switch self {
        case .caution: (PaletteHue.amber.hex(400), PaletteHue.amber.hex(950))
        case .danger: (PaletteHue.compass.hex(500), "#ffffff")
        }
    }
}

extension PaletteHue {
    func hex(_ shade: Int) -> String {
        String(format: "#%06x", ramp[Self.shades.firstIndex(of: shade)!] & 0xFFFFFF)
    }
}

nonisolated enum HazardCallouts {
    static let dangerKinds: Set<String> = ["ford", "flood_prone", "icy_bridge", "low_clearance", "tram_crossing"]
    static let maxCallouts = 3
    /// Bounds the markers a long route's overview mounts.
    static let maxRouteCallouts = 60
    static let minRangeMeters = 250.0
    static let rangeSec = 30.0
    /// Nearer the next turn than this, a bubble would sit on the turn's.
    static let turnClearanceMeters = 25.0
    /// A sign this close to the turn is under the turn bubble's tail.
    static let signTurnClearanceMeters = 12.0
    /// A sign goes this far before the puck reaches it, so it never draws over the puck.
    static let signPassMeters = 5.0
    /// Hazards closer together than this would stack into one blob; a sign wins over a bubble.
    static let spacingMeters = 20.0

    static func isHazardSign(_ kind: String) -> Bool {
        HazardSignKind(rawValue: kind) != nil
    }

    /// Alertable hazards ahead of `s` that aren't signs, nearest first, within a speed-scaled range.
    static func hazardCallouts(_ route: NavRoute, s: Double, speed: Double, turnAt: Double?) -> [HazardCallout] {
        let range = max(minRangeMeters, speed * rangeSec)
        var callouts: [HazardCallout] = []
        for hazard in bubbleHazards(route, s: s, turnAt: turnAt) {
            if hazard.startDistance - s > range || callouts.count == maxCallouts { break }
            callouts.append(HazardCallout(hazard: hazard, tone: HazardTone(kind: hazard.kind), compact: !callouts.isEmpty))
        }
        return callouts
    }

    /// Every bubble along the rest of the route, icon only, for browsing it zoomed out.
    static func routeHazardCallouts(_ route: NavRoute, s: Double, turnAt: Double?) -> [HazardCallout] {
        bubbleHazards(route, s: s, turnAt: turnAt).prefix(maxRouteCallouts)
            .map { HazardCallout(hazard: $0, tone: HazardTone(kind: $0.kind), compact: true) }
    }

    private static func bubbleHazards(_ route: NavRoute, s: Double, turnAt: Double?) -> LazySequence<UnfoldSequence<NavHazard, Int>> {
        let signs = route.hazards.filter { isHazardSign($0.kind) }.map(\.startDistance)
        var sign = 0
        var last = -Double.infinity
        return sequence(state: 0) { (i: inout Int) -> NavHazard? in
            while i < route.hazards.count {
                let hazard = route.hazards[i]
                i += 1
                let at = hazard.startDistance
                if at < s { continue }
                if !Hazards.isAlertable(hazard) || isHazardSign(hazard.kind) || Hazards.isAtTurn(route, hazard) { continue }
                if let turnAt, abs(at - turnAt) < turnClearanceMeters { continue }
                while sign < signs.count && signs[sign] <= at - spacingMeters { sign += 1 }
                let nearSign = sign < signs.count && signs[sign] - at < spacingMeters
                if at - last < spacingMeters || nearSign { continue }
                last = at
                return hazard
            }
            return nil
        }.lazy
    }
}
