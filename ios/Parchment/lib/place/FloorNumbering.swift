import Foundation

/// How a building's floors are counted, the web's `FloorNumbering`.
nonisolated enum FloorNumbering: String, CaseIterable, Sendable {
    case zeroBased = "zero-based"
    case oneBased = "one-based"

    /// An OSM `level` as the user counts floors, or nil when it reads as is. `level` is zero-based.
    func level(_ value: String) -> String? {
        guard self == .oneBased, let match = value.prefixMatch(of: /\s*[+-]?\d+/), let floor = Int(match.output.trimmingCharacters(in: .whitespaces))
        else { return nil }
        return String(floor + 1)
    }
}
