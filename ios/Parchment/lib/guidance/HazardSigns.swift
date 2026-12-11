import Foundation

// The web's `lib/guidance/hazard-signs.ts`: lights, stop and yield signs and rail crossings drawn as small signs on the
// route, as SVG paths in logical pixels.

nonisolated struct SignStroke: Equatable, Sendable {
    var d: String
    var fill: String?
    var stroke: String?
    var width: Double?
}

nonisolated struct HazardSign: Equatable, Sendable {
    var width: Double
    var height: Double
    /// Painted in order, so outlines go first.
    var strokes: [SignStroke]
}

enum HazardSigns {
    private static let octagon = "M6.6 1h6.8L19 6.6v6.8L13.4 19H6.6L1 13.4V6.6Z"
    private static let white = "#ffffff"

    private static func lamp(_ cy: String, _ fill: String) -> SignStroke {
        SignStroke(d: "M4.6 \(cy)a2.4 2.4 0 1 0 4.8 0 2.4 2.4 0 1 0-4.8 0Z", fill: fill)
    }

    static func sign(_ kind: HazardSignKind) -> HazardSign {
        let red = PaletteHue.compass.hex(500)
        switch kind {
        case .trafficSignals:
            return HazardSign(width: 14, height: 26, strokes: [
                SignStroke(d: "M4 1h6a3 3 0 0 1 3 3v18a3 3 0 0 1-3 3H4a3 3 0 0 1-3-3V4a3 3 0 0 1 3-3Z",
                           fill: PaletteHue.ink.hex(950), stroke: white, width: 1.5),
                lamp("6.5", "#f0533f"),
                lamp("13", "#f5b52e"),
                lamp("19.5", "#3cba6a"),
            ])
        case .stop:
            return HazardSign(width: 20, height: 20, strokes: [
                SignStroke(d: octagon, fill: red, stroke: white, width: 1.5),
                SignStroke(d: "M7.4 3h5.2L17 7.4v5.2L12.6 17H7.4L3 12.6V7.4Z", stroke: white, width: 0.9),
            ])
        case .giveWay:
            return HazardSign(width: 22, height: 20, strokes: [
                SignStroke(d: "M2.5 2.5h17L11 17.5Z", stroke: white, width: 5),
                SignStroke(d: "M2.5 2.5h17L11 17.5Z", fill: white, stroke: red, width: 2.5),
            ])
        case .railCrossing:
            return HazardSign(width: 22, height: 22, strokes: [
                SignStroke(d: "M2.6 2.6l16.8 16.8M19.4 2.6 2.6 19.4", stroke: white, width: 8),
                SignStroke(d: "M3.5 3.5l15 15M18.5 3.5l-15 15", stroke: red, width: 5.5),
                SignStroke(d: "M4.5 4.5l13 13M17.5 4.5l-13 13", stroke: white, width: 2.5),
            ])
        }
    }
}
