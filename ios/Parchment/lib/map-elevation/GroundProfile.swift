import Foundation

/// The web's `groundProfile` (`over-buildings.ts`): a line held at the terrain's height, which the fork draws in 3D
/// and so above the buildings, where a flat line would drape beneath them.
nonisolated enum GroundProfile {
    /// One run per line: `~` then lng, lat (1e-7°) and height (dm), deltas after the first; runs joined by `;`.
    static func of(_ lines: [[[Double]]]) -> String {
        lines.compactMap(run).joined(separator: ";")
    }

    private static func run(_ positions: [[Double]]) -> String? {
        guard positions.count >= 2 else { return nil }
        var values: [String] = []
        var lng = 0, lat = 0
        for position in positions {
            let x = Int((position[0] * 1e7).rounded()), y = Int((position[1] * 1e7).rounded())
            values += [String(x - lng), String(y - lat), "0"]
            lng = x
            lat = y
        }
        return "~" + values.joined(separator: ",")
    }
}
