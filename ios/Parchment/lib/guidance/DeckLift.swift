import Foundation
import ParchmentKit

/// How far above the ground the route runs where it crosses a 3D bridge deck, from the web's `lib/guidance/deck-lift.ts`.
nonisolated enum DeckLift {
    /// Metres along the route, start to end.
    struct Span: Equatable, Sendable {
        var start: Double
        var end: Double
    }

    struct Profile: Equatable, Sendable {
        var step: Double
        var lift: [Double]
    }

    static let step = 5.0
    /// Deck ends run on past the way, so a bridge the route reports may carry it a little beyond either end.
    private static let bridgeSlack = 20.0

    /// Where the route may ride a deck: on the bridges it reports, and anywhere along a segment whose edges say
    /// nothing of bridges, so a route under a deck stays down.
    static func bridgeSpans(_ route: NavRoute) -> [Span] {
        var spans: [Span] = []
        func add(_ start: Double, _ end: Double) {
            if let last = spans.last, start <= last.end {
                spans[spans.count - 1].end = max(last.end, end)
            } else {
                spans.append(Span(start: start, end: end))
            }
        }
        for segment in route.segments {
            let edges = route.edges.filter { $0.segmentIndex == segment.index }
            if !edges.contains(where: { $0.roadEnvironment != nil }) {
                add(segment.startDistance, segment.endDistance)
            } else {
                for edge in edges where edge.roadEnvironment == "bridge" {
                    add(edge.startDistance - bridgeSlack, edge.endDistance + bridgeSlack)
                }
            }
        }
        return spans
    }

    static func rides(_ spans: [Span], _ s: Double) -> Bool {
        spans.contains { s >= $0.start && s <= $0.end }
    }

    /// Samples the route every `step` metres: `deckAt(point, bearing)` is the deck stood on facing that way, nil off
    /// decks, and `groundAt` the terrain there.
    static func profile(_ route: NavRoute, step: Double = step,
                        deckAt: (Coordinates, Double) -> Double?, groundAt: (Coordinates) -> Double?) -> Profile {
        let n = max(1, Int((route.length / step).rounded(.up)) + 1)
        var lift = [Double](repeating: 0, count: n)
        let spans = bridgeSpans(route)
        for i in 0..<n {
            let s = min(route.length, Double(i) * step)
            guard rides(spans, s) else { continue }
            let p = route.point(at: s)
            guard let deck = deckAt(p, route.bearing(at: s)) else { continue }
            lift[i] = max(0, deck - (groundAt(p) ?? 0))
        }
        return Profile(step: step, lift: lift)
    }

    /// `liftPixels`: how far up the screen a point `metres` above the ground draws at this scale and pitch.
    static func pixels(_ metres: Double, metresPerPoint: Double, pitch: Double) -> Double {
        guard metres > 0, metresPerPoint > 0 else { return 0 }
        return metres / metresPerPoint * sin(pitch * .pi / 180)
    }

    static func lift(_ profile: Profile?, at s: Double) -> Double {
        guard let profile, !profile.lift.isEmpty else { return 0 }
        let x = max(0, s / profile.step)
        let last = profile.lift.count - 1
        let i = min(last, Int(x.rounded(.down)))
        let j = min(last, i + 1)
        let t = x - Double(i)
        return profile.lift[i] * (1 - t) + profile.lift[j] * t
    }
}
