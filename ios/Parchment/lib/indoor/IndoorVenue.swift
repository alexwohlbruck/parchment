import Foundation

/// A venue's floors, from its outline in the indoor tiles (`lib/indoor/indoor-venue.ts`).
nonisolated struct IndoorLevel: Equatable, Sendable {
    var level: Double
    var name: String
}

/// The venue in view, its floors top first, and the one that shows; nil is its outside.
nonisolated struct IndoorFocus: Equatable, Sendable {
    var venue: Int64
    var name: String?
    var levels: [IndoorLevel]
    var level: Double?
}

nonisolated enum IndoorVenue {
    /// Levels from `"-1;0;1"` and names from `"-1=B1;0=G"`, top floor first.
    static func levels(_ levels: String?, names: String?) -> [IndoorLevel] {
        var named: [Double: String] = [:]
        for pair in (names ?? "").split(separator: ";") {
            guard let at = pair.dropFirst().firstIndex(of: "="), let level = Double(pair[..<at]) else { continue }
            named[level] = String(pair[pair.index(after: at)...])
        }
        let numbers = Set((levels ?? "").split(separator: ";").compactMap { Double($0) }.filter(\.isFinite))
        return numbers.sorted(by: >).map { IndoorLevel(level: $0, name: named[$0] ?? levelNumber($0)) }
    }

    /// The names the venue's signs give its levels, leaving out the ones only numbered.
    static func signedNames(_ levels: [IndoorLevel]) -> [Double: String] {
        Dictionary(levels.filter { $0.name != levelNumber($0.level) }.map { ($0.level, $0.name) }, uniquingKeysWith: { first, _ in first })
    }

    /// 0 is G and basements are B1, B2…, as most building signage numbers them.
    private static func levelNumber(_ level: Double) -> String {
        if level == 0 { return "G" }
        guard level == level.rounded() else { return String(level) }
        return level < 0 ? "B\(Int(-level))" : String(Int(level))
    }
}
